# Tester la saga des congés

## Démarrer la démonstration

À la racine, avec Java 21, Maven et Docker Compose, exécuter les commandes suivantes. La première produit les JAR montés en lecture seule dans les trois conteneurs Java.

```powershell
mvn -pl employee-service,leave-service,notification-service -am clean package -DskipTests
docker compose -f compose.saga.yml up -d
docker compose -f compose.saga.yml ps -a
```

Attendre la fin du conteneur `topics` (code 0), puis le démarrage des trois applications. Le projet Compose `hr-saga-demo` possède ses propres volumes PostgreSQL et Kafka. Il expose Employee sur 18081, Leave sur 18082, Notification sur 18084 et Mailpit sur 18025. Les applications de la démo utilisent directement ces adresses, sans passer par Eureka ou par la Gateway.

## Ce que la saga change

Avant, Leave interrogeait Employee pendant le POST. Kafka transportait ensuite une demande d’envoi d’e-mail. Désormais, le POST écrit le congé et l’événement initial dans la même transaction PostgreSQL. Il retourne **202 Accepted**, un identifiant et un en-tête `Location`. Le client suit la progression avec `GET /api/leaves/{id}`. Les erreurs de saisie locales, par exemple des dates inversées, donnent toujours un 400.

| Fait Kafka | Service qui réagit | Effet observable |
|---|---|---|
| `leave.requested` | Employee | Recherche l’employé dans sa base. |
| `leave.employee.validated` | Employee | Fige l’adresse e-mail à la validation puis tente de réserver les jours. |
| `leave.employee.refused` | Leave | Passe à `REJECTED` et conserve le motif. |
| `leave.balance.reserved` | Leave | Passe à `PENDING / READY_FOR_DECISION`. Le responsable peut décider. |
| `leave.balance.refused` | Leave | Passe à `REJECTED`. Le solde reste intact. |
| `leave.approved` | Notification | Envoie le courriel à l’adresse figée. La réservation reste consommée. |
| `leave.rejected` | Employee | Libère une éventuelle réservation active. Le solde remonte du nombre de jours réservés. |

C’est une chorégraphie : chaque propriétaire réagit à un fait et valide sa transaction locale. Leave possède la demande et la décision du responsable. Employee possède le solde et ses réservations. Notification envoie le courrier après approbation. Payroll continue de lire les congés sans solde approuvés pour calculer la paie.

### Choix métier pour la démonstration

- Chaque employé dispose de **25 jours par année civile**, réglables avec `saga.annual-days` dans Employee. Les dates de début et de fin comptent, week-ends compris. Une demande annuelle sur deux années doit être fractionnée.
- Les types `SICK` et `UNPAID` suivent la même validation, avec une réservation de zéro jour.
- `status` porte la décision RH. `sagaPhase` distingue la validation en cours (`VALIDATING`), la réservation acquise (`READY_FOR_DECISION`) et la décision définitive (`COMPLETED`). Une décision prématurée ou répétée renvoie 409.
- Pour corriger une nouvelle demande déjà réservée, la refuser puis en créer une autre. Les dates et le type publiés restent ainsi cohérents avec la réservation. Les anciennes demandes ont une phase nulle et gardent leurs opérations historiques de modification et de suppression en attente. Elles ne génèrent pas de réservation rétroactive. Une décision sur une ancienne demande met uniquement à jour son statut.

### Livraison et rejeu

`contrat-event` définit le snapshot et les sept noms de topics en Java pur. Chaque message porte un `eventId`, une version, un instant UTC, le `correlationId` égal à la clé du POST et le `causationId` de l’événement précédent. La clé Kafka est l’identifiant du congé. Chaque topic possède trois partitions dans la démo.

`saga-messaging` place les faits à envoyer dans `saga_outbox` avec la modification métier. Un relais les retire après acquittement Kafka. Une coupure du broker laisse donc un événement à reprendre. Une panne entre l’envoi et la suppression peut le livrer deux fois. Employee mémorise les événements traités dans `saga_inbox`, sérialise les réservations concurrentes du même employé et impose une réservation unique par congé. Leave verrouille la demande et vérifie sa phase avant de la faire avancer. La libération ne touche qu’une réservation active. L’envoi SMTP reste soumis aux doublons si Notification s’arrête après l’envoi et avant la validation de l’offset.

## Exécuter la collection Postman

Importer `docs/Saga-conges.postman_collection.json`, puis lancer toute la collection avec **Run collection**, une itération et **500 ms** de délai entre requêtes. Le Runner crée un employé distinct à chaque exécution, mémorise les identifiants et réinterroge les ressources pendant les transitions. Pour un envoi manuel, répéter les GET d’attente jusqu’à l’état attendu.

| Parcours | Observation attendue |
|---|---|
| Soumettre deux jours annuels | POST 202, puis `READY_FOR_DECISION`. Le solde passe de 25 à 23. |
| Rejouer le POST avec la même clé | 200, même identifiant, `Idempotent-Replayed: true`. |
| Refuser après réservation | PUT 200, `REJECTED`, puis retour du solde à 25. Un second refus donne 409. C’est la compensation. |
| Soumettre deux jours et approuver | `APPROVED`, solde de 23, un e-mail avec le numéro du congé dans [Mailpit](http://localhost:18025). |
| Demander 31 jours avec 23 disponibles | POST 202, puis `REJECTED`, motif « Solde annuel insuffisant ». |
| Utiliser un employé inexistant | POST 202, puis `REJECTED`, motif « Employé inconnu ». |

### Exemple manuel

Dans Postman, envoyer `POST http://localhost:18082/api/leaves` avec `Content-Type: application/json` et `Idempotency-Key: conge-demo-001`. Remplacer 1 par l’identifiant de l’employé créé dans Employee.

```json
{"employeeId":1,"type":"ANNUAL","startDate":"2027-03-01","endDate":"2027-03-02","reason":"Vacances"}
```

Lire `GET http://localhost:18082/api/leaves/{id}`. Une fois la phase `READY_FOR_DECISION` atteinte, lire `GET http://localhost:18081/api/employees/1/leave-balance?year=2027`, envoyer `PUT http://localhost:18082/api/leaves/{id}/reject` sans corps et relire le solde. Le PUT peut répondre avant que le crédit soit visible.

### Observer la reprise et les données

- Arrêter **Notification** avec `docker compose -f compose.saga.yml stop notification-service`, approuver une demande prête, puis redémarrer avec `docker compose -f compose.saga.yml start notification-service`. Après reprise, retrouver le numéro du congé dans Mailpit.
- Arrêter **Kafka** avec `docker compose -f compose.saga.yml stop kafka`. Soumettre une nouvelle clé et constater 202 puis `VALIDATING`. Redémarrer Kafka avec `docker compose -f compose.saga.yml start kafka`. Le relais reprend et la phase évolue.
- Lire les réservations avec `docker compose -f compose.saga.yml exec postgres psql -U demo -d employee_db -c "select leave_id, employee_id, days, released from leave_reservation order by leave_id"`. Après compensation, la ligne existe toujours avec `released = t`.
- Pour utiliser la Gateway existante, régler les variables Postman `employee` et `leave` sur `http://localhost:8080/employee-service` et `http://localhost:8080/leave-service`. Les applications doivent partager un broker avec les sept topics (voir le service `topics` de Compose) et leurs bases respectives. Le Config Server doit fournir le même broker aux trois services.
- Arrêter la démo avec `docker compose -f compose.saga.yml down`. Les volumes conservent les réservations, les messages et les offsets entre deux lancements.
