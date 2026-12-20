# TP V8.1 — Fiabiliser la saga des congés

## Ce que le TP ajoute à la V8.0

En V8.0, la demande et son message étaient déjà écrits ensemble dans PostgreSQL. Le relais effaçait ensuite la ligne après publication. Employee mémorisait les identifiants reçus, tandis que Notification pouvait renvoyer un e-mail si Kafka livrait de nouveau une approbation.

| Exigence du TP | Application RH |
|---|---|
| Conserver la preuve de publication | Leave et Employee écrivent le JSON une seule fois dans `outbox_event`, dans la transaction métier. Le JSON stocké et la clé du congé sont transmis tels quels à Kafka. |
| Publier uniquement après validation | Un listener asynchrone déclenché après commit tente l’envoi immédiat. En cas de rollback, le congé et le message disparaissent ensemble. |
| Reprendre les publications en échec | Le relais sélectionne les lignes en statut 0 de plus de 30 s, toutes les 15 s par défaut. Un délai de réservation temporaire du lot évite que plusieurs instances le reprennent simultanément et expire si une instance s’arrête. |
| Matérialiser l’acquittement | Une transaction indépendante marque `statut=1` et renseigne `envoye_le` après confirmation du broker. En cas d’échec, la ligne reste en 0. |
| Dédoublonner au point de consommation | Chaque consommateur insère d’abord l’UUID dans `processed_event`. L’insertion et l’effet en base partagent la transaction. Un conflit d’unicité signifie que le message a déjà été traité. |
| Protéger l’effet externe | Notification utilise PostgreSQL/JPA dans `notification_db`. La garde par UUID protège contre un rejeu fidèle. La table `approval_notice`, avec le numéro de congé en clé primaire, protège aussi contre une seconde approbation du même congé sous un nouvel UUID. |

Les rôles client et réservation du TP sont tous les deux assurés par Employee. Les sept topics, les clés Kafka, les contrats et les URL de la V8.0 sont conservés. Le TP prescrit `acks=1` sur son broker de démonstration à un nœud. L’idempotence producteur est désactivée. Les consommateurs continuent à lire le JSON typé `LeaveEvent`. Les réglages portent sur `saga.outbox.delay-ms` et `saga.outbox.min-age-ms`.

## Lancer et migrer

Arrêter les instances **V8.0** de Leave et Employee avant le premier lancement V8.1 sur leurs bases. Le démarrage importe automatiquement les messages en attente et les UUID déjà connus depuis `saga_outbox` et `saga_inbox`, puis conserve les anciennes tables sous les noms suffixés `_v80`. La date des anciennes marques importées correspond à la migration. Les publications déjà effacées en V8.0 et les e-mails envoyés sans journal en V8.0 ne peuvent pas être reconstitués.

### Démo Docker

Depuis la racine, avec Docker Desktop et Java 21 :

```powershell
docker compose -f compose.saga.yml stop employee-service leave-service notification-service
mvn -pl employee-service,leave-service,notification-service -am clean package -DskipTests
docker compose -f compose.saga.yml up -d --force-recreate employee-service leave-service notification-service
```

Le conteneur `notification-db-init` crée `notification_db` également sur un volume PostgreSQL V8.0 existant. Un code de sortie 0 est normal pour ce conteneur et pour `topics`. Les trois services HTTP et Mailpit conservent leurs ports du guide V8.

### IntelliJ et Config Server

Les changements de code et de configuration sont sur la branche locale `codex/tp-v8.1-outbox` de leurs dépôts respectifs. Pour tester la configuration locale avant publication, définir ces deux variables dans la configuration de lancement IntelliJ de **ConfigServerApplication** :

```properties
SPRING_CLOUD_CONFIG_SERVER_GIT_URI=file:///C:/Users/thinkpad/Downloads/config-repo-hr-project
SPRING_CLOUD_CONFIG_SERVER_GIT_DEFAULT_LABEL=codex/tp-v8.1-outbox
```

Après redémarrage du Config Server, vérifier dans `http://localhost:8888/leave-service/default` que le producteur utilise `org.apache.kafka.common.serialization.StringSerializer`. Sur cette machine, `notification_db` a déjà été créée sur le PostgreSQL local.

Arrêter les anciennes applications. Dans le dépôt de configuration servi par Config Server, Leave et Employee doivent utiliser `StringSerializer`, `acks=1`, `enable.idempotence=false` et les deux clés de réglage du relais. La configuration de Notification doit pointer vers PostgreSQL, base `notification_db`, avec mise à jour du schéma JPA. Depuis `psql` connecté à `postgres`, le script `docs/notification-db.sql` crée cette base si nécessaire. Redémarrer les applications après mise à disposition des configurations V8.1. L’ancien producteur JSON, s’il est réintroduit par une configuration distante, ré-encode le message et casse le contrat.

## Tester

1. **Nominal et refus métier.** Importer la [collection Postman](Saga-conges.postman_collection.json). Lancer une itération à 500 ms comme en V8.0. Pour la démo, Employee est sur 18081, Leave sur 18082 et Mailpit sur 18025.
2. **Panne et reprise.** Dans la démo, arrêter le broker avec `docker compose -f compose.saga.yml stop kafka`. Soumettre un nouveau POST avec une nouvelle clé. Vérifier HTTP 202 puis la ligne en 0 dans `leave_db`. Après l’échec du premier envoi, redémarrer avec `docker compose -f compose.saga.yml start kafka`. La ligne passe en 1 et la demande atteint `READY_FOR_DECISION`.
3. **Rejeu et redémarrage.** Le script ci-dessous automatise la panne, la reprise, l’approbation puis deux rejeux après redémarrage de Notification. Il attend qu’un deuxième message sur la même partition ait été traité avant de compter les e-mails. Il crée un employé de démonstration et travaille uniquement sur le Compose du projet. Exécuter ce scénario séparément du Runner Postman.

```powershell
python docs/test-outbox.py
```

Pour le test manuel, copier la colonne `payload` d’une ligne `leave.approved` en statut 1. Dans Kafka UI sur le **même broker**, publier cette chaîne JSON sur `leave.approved`, avec la valeur de `cle_partition` en clé. Conserver le même `eventId`. Le journal de Notification indique le rejeu ignoré, la marque reste unique et Mailpit contient toujours un seul e-mail pour ce congé. Si seule la valeur de `eventId` change, une deuxième marque existe et la contrainte sur `approval_notice` protège encore l’e-mail.

### Exemple à saisir dans Postman pendant la panne

Dans la démo, envoyer **POST** `http://localhost:18082/api/leaves`. Dans **Headers**, ajouter `Idempotency-Key: tp81-reprise-001` (changer de clé à chaque nouvelle démonstration). Dans **Body → raw → JSON**, utiliser l’identifiant d’un employé existant :

```json
{"employeeId":1,"startDate":"2027-03-01","endDate":"2027-03-02","type":"ANNUAL","reason":"Test reprise V8.1"}
```

Conserver l’identifiant du congé retourné avec le 202. Après redémarrage du broker, interroger **GET** `/api/leaves/{id}`, puis envoyer **PUT** `/api/leaves/{id}/approve` sans corps une fois la phase `READY_FOR_DECISION` atteinte. Pour rejouer ensuite l’approbation, récupérer les champs avec `SELECT cle_partition, payload FROM outbox_event WHERE topic='leave.approved' AND payload::jsonb->>'correlationId'='tp81-reprise-001';` dans `leave_db`.

### Vérifications dans psql

Dans la démo, ouvrir `docker compose -f compose.saga.yml exec postgres psql -U demo -d leave_db`. Avec IntelliJ, ouvrir psql sur le PostgreSQL local. Remplacer les exemples de clé et d’UUID par ceux de la demande.

```sql
\c leave_db
SELECT id, topic, cle_partition, statut, cree_le, envoye_le, event_id
FROM outbox_event WHERE payload::jsonb->>'correlationId' = 'ma-cle' ORDER BY id;

\c employee_db
SELECT leave_id, days, released FROM leave_reservation ORDER BY leave_id DESC;
SELECT event_id, traite_le FROM processed_event ORDER BY traite_le DESC LIMIT 5;

\c notification_db
SELECT event_id, traite_le FROM processed_event ORDER BY traite_le DESC LIMIT 5;
SELECT leave_id FROM approval_notice ORDER BY leave_id DESC LIMIT 5;
```

Le test Maven `LeaveServiceApplicationTests.rollbackRemovesBothLeaveAndEvent` annule volontairement une transaction après avoir vérifié que sa ligne outbox est visible. Il vérifie ensuite l’absence du congé et de l’événement.

## Résultats vérifiés sur la démo

- Les quatre tests Maven des trois services passent, dont le rollback réel de Leave sur PostgreSQL.
- La collection Postman V8 passe après migration, y compris les refus, la compensation et la vérification Mailpit.
- Le scénario V8.1 a obtenu HTTP 202 pendant la panne. La ligne `leave.requested` est passée de 0 à 1 après reprise. Pour le congé de test n° 18, le rejeu fidèle puis le rejeu sous un nouvel UUID après redémarrage de Notification ont laissé une seule réservation active, un seul e-mail et un solde de 23 jours.
- Les identifiants déjà mémorisés dans l’inbox Employee V8.0 de la démo sont présents dans `processed_event`.

## Limites et rétention

La livraison peut être répétée après un crash entre l’ack Kafka et le commit de cet ack en base. La garde en base absorbe ce rejeu. SMTP reste externe à PostgreSQL : si Mailpit accepte le courriel juste avant une panne empêchant le commit de Notification, le rejeu peut renvoyer le courriel.

Pour ce TP, les journaux sont conservés, y compris après redémarrage. Aucune purge automatique ne supprime les preuves utilisées dans les tests. En exploitation, le propriétaire de chaque base peut archiver les lignes envoyées après une période d’audit convenue. Les lignes en attente doivent être conservées et la durée de rétention des marques doit couvrir toute la fenêtre de rejeu autorisée, y compris les restaurations Kafka.
