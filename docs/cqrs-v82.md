# V8.2 — Lire le détail d’un congé avec Employee arrêté

## Pourquoi Leave

La V8.1 reconstruisait chaque détail avec la demande et un appel HTTP à Employee. La liste effectuait jusqu’à un appel par employé distinct. La V8.2 prépare la réponse à l’arrivée des événements et la conserve dans PostgreSQL. La motivation principale est la forme de la réponse, enrichie de données détenues ailleurs. La réduction du nombre de lectures réseau est un second bénéfice. Les deux modèles partagent la base, donc leur capacité et leurs pannes PostgreSQL restent liées.

Un BFF compose les réponses au moment où une application les demande. Ici, Leave possède une copie locale durable et peut servir les détails pendant une panne d’Employee. Le nom, le poste et le département correspondent à la validation du congé. Une modification ultérieure de la fiche employé ne réécrit pas les congés historiques.

| Service | Décision |
|---|---|
| Leave | CQRS pour les GET. Le détail et la liste combinent congés et profils employés. |
| Employee | Son CRUD et son calcul du solde lisent les données locales. Il publie le profil au moment de la validation. |
| Notification | L’inbox protège l’envoi d’e-mails. Il n’existe pas de lecture métier composée à projeter. |
| Payroll | Les détails de paie sont aussi un candidat. Les faits de la saga congés ne couvrent ni l’ensemble des salariés ni les changements de salaire. Une projection de paie nécessiterait son propre contrat et une politique de fraîcheur avant le calcul. |

## Modèles et événements

| Opérations | Entité | Table | Repository |
|---|---|---|---|
| Création et décisions | LeaveRequest | leave_requests | LeaveRequestRepository |
| Liste, détail, filtres et jours sans solde | LeaveView | leave_view | LeaveViewRepository |

La transaction du POST crée la demande, la ligne de lecture et l’événement dans `outbox_event`. Un rollback retire les trois. Pour les anciennes demandes sans saga, les modifications, décisions et suppressions locales synchronisent aussi leur vue. Les GET renvoient 404 pour un identifiant absent de la vue et ne déclenchent aucune reconstruction.

Le groupe Kafka `leave-view-v82` a ses propres offsets. Il consomme chaque fait dans une transaction dédiée. Le groupe `leave-decisions-v8` reste responsable des transitions métier. Le rang est déterminé par le topic. La projection n’utilise pas le journal `processed_event` des décisions.

| Fait | Rang de lecture | Résultat |
|---|---:|---|
| POST | 0 | PENDING / VALIDATING |
| leave.employee.validated | 1 | PENDING / VALIDATING, profil enrichi |
| leave.balance.reserved | 2 | PENDING / READY_FOR_DECISION |
| leave.employee.refused, leave.balance.refused, leave.rejected | 3 | REJECTED / COMPLETED, motif de refus |
| leave.approved | 3 | APPROVED / COMPLETED |

Le verrou PostgreSQL par identifiant sérialise la création et les mises à jour concurrentes de la projection. Un ancien fait ne peut pas faire reculer le statut. Un profil manquant peut être complété si la décision arrive avant les données Employee. Un événement portant une autre clé de corrélation pour un identifiant déjà projeté est ignoré.

Un GET peut brièvement être en retard sur le PUT. Les décisions contrôlent le statut d’écriture sous verrou. En cas de 409 juste après une réservation, vérifier la phase et attendre la consommation par le groupe métier avant de retenter. La lecture des jours sans solde par Payroll est elle aussi soumise au délai de projection.

## Démonstration Postman

Démarrer Docker Desktop puis lancer depuis la racine du projet :

```powershell
docker compose -f compose.saga.yml stop employee-service leave-service notification-service
mvn -pl employee-service,leave-service,notification-service -am clean package -DskipTests
docker compose -f compose.saga.yml up -d --force-recreate employee-service leave-service notification-service
```

Attendre que les trois applications soient démarrées. Réimporter la [collection](Saga-conges.postman_collection.json), lancer les 22 requêtes dans l’ordre avec 500 ms de délai. Elle vérifie la compensation, les refus, l’approbation et l’e-mail. Les requêtes 20 à 22 vérifient le détail, la liste filtrée et le 404. Relever l’ID de la demande approuvée à l’étape 12.

**Test d’autonomie** — dans Postman, faire `GET http://localhost:18082/api/leaves/{id}/details` sans body, en remplaçant `{id}`. Relever `employee.fullName`, `employee.email`, `employee.position` et `status`. Arrêter Employee :

```powershell
docker compose -f compose.saga.yml stop employee-service
```

Renvoyer le même GET. La réponse doit être identique, HTTP 200 avec `employeeStatus=OK`. Redémarrer ensuite Employee :

```powershell
docker compose -f compose.saga.yml start employee-service
```

**Depuis IntelliJ**, utiliser le port 8082 pour Leave et 8081 pour Employee. Pour tester via la Gateway, utiliser `http://localhost:8080/leave-service/api/leaves/{id}/details`. Arrêter et relancer Employee dans IntelliJ pour ce scénario. Le démarrage Docker est indépendant. Les noms des topics et les paramètres de l’outbox V8.1 restent utilisables.

## Vérification SQL et rejeu

Dans la démo, ouvrir `docker compose -f compose.saga.yml exec postgres psql -U demo -d leave_db`.

```sql
SELECT r.id, r.status AS ecriture, v.status AS lecture, v.saga_phase,
       v.employee_name, v.department_name, v.progress, v.decision_reason
FROM leave_requests r LEFT JOIN leave_view v ON v.id = r.id
ORDER BY r.id DESC LIMIT 10;
```

Pour tester l’ordre, reprendre le JSON de `leave.employee.validated` dans l’outbox d’Employee pour un congé déjà approuvé. Changer uniquement l’UUID `eventId` et publier sur le même topic avec le numéro de congé en clé. Observer que la vue reste APPROVED au rang 3. Le test Maven `rebuildsFromEventsAndIgnoresLateValidation` rejoue les faits dans le désordre dans une transaction de test, sans déplacer les offsets sur le broker de développement.

Les demandes antérieures sont initialisées au démarrage depuis les données locales disponibles. Un profil V8.1 incomplet reste signalé par `UNAVAILABLE` si le nom manque. Pour reconstruire les enrichissements, arrêter Leave et rejouer **uniquement** les offsets de `leave-view-v82` sur les événements conservés. Une demande en attente sans aucun événement Employee a besoin de sa ligne initiale. La rétention Kafka limite les champs reconstructibles.

### Reconstruire dans une démo isolée

Les commandes suivantes permettent de vérifier le rejeu sans effacer les données de la démo principale. Dans une **copie de test** de l’environnement, relever le détail d’un congé V8.2 approuvé et son numéro. Arrêter Leave, puis vérifier que le groupe de projection est inactif. Pour réinitialiser sa position, utiliser uniquement ce groupe :

```powershell
docker compose -f compose.saga.yml stop leave-service
docker compose -f compose.saga.yml exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:9092 --group leave-view-v82 --describe --state
docker compose -f compose.saga.yml exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:9092 --group leave-view-v82 --reset-offsets --to-earliest --all-topics --execute
```

Sur la copie de test uniquement, retirer les enrichissements d’une ligne de lecture en remplaçant `21` par l’identifiant choisi :

```sql
UPDATE leave_view SET employee_name=NULL, employee_position=NULL,
    department_name=NULL, employee_status='UNAVAILABLE'
WHERE id=21;
```

Relancer Leave avec `docker compose -f compose.saga.yml start leave-service`. Vérifier que le profil est reconstitué par les faits d’Employee et que le statut final est identique. Cette variante isole l’effet du rejeu Kafka de la reprise des demandes existantes au démarrage.

### Résultats observés

Les six tests Maven des trois services passent sur PostgreSQL. Les 19 demandes de la démo V8.1 ont chacune retrouvé une vue avec le même statut. Les 22 requêtes de la collection sont passées. Après arrêt d’Employee, le détail du congé 21 a rendu HTTP 200 et le même JSON qu’avant l’arrêt. Une seule réservation active existait pour ce congé. Le département était nul pour l’employé de démonstration créé sans département. Le test automatisé du modèle de lecture vérifie également le cas d’un département renseigné.
