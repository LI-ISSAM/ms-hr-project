"""Validation V8.1 sur la démo compose.saga.yml en cours d'exécution (Python 3)."""
import json
import subprocess
import time
import uuid
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.error import URLError

ROOT = Path(__file__).resolve().parents[1]
COMPOSE = ["docker", "compose", "-f", "compose.saga.yml"]
LEAVES = "http://localhost:18082/api/leaves"
EMPLOYEES = "http://localhost:18081/api/employees"


def compose(*args, stdin=None):
    result = subprocess.run([*COMPOSE, *args], input=stdin, cwd=ROOT, text=True,
                            encoding="utf-8", capture_output=True, timeout=100)
    if result.returncode:
        raise RuntimeError(result.stderr or result.stdout)
    return result.stdout.strip()


def sql(db, statement):
    return compose("exec", "-T", "postgres", "psql", "-XAt", "-U", "demo", "-v",
                   "ON_ERROR_STOP=1", "-d", db, "-c", statement)


def http(url, method="GET", data=None, key=None, expected=200):
    headers = {"Content-Type": "application/json"}
    if key:
        headers["Idempotency-Key"] = key
    body = None if data is None else json.dumps(data).encode()
    with urlopen(Request(url, data=body, headers=headers, method=method), timeout=10) as response:
        assert response.status == expected, (url, response.status)
        return json.load(response)


def wait_for(check, label, seconds=180):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        try:
            if check():
                return
        except URLError:
            pass
        time.sleep(1)
    raise RuntimeError("Délai dépassé : " + label)


def replay(topic, key, payload):
    compose("exec", "-T", "kafka", "/opt/kafka/bin/kafka-console-producer.sh",
            "--bootstrap-server", "kafka:9092", "--topic", topic, "--property", "parse.key=true",
            stdin=f"{key}\t{payload}\n")


def main():
    token = str(uuid.uuid4())
    email = f"saga-{token}@example.org"
    emp = http(EMPLOYEES, "POST", {"firstName": "Sara", "lastName": "V81",
               "email": email, "baseSalary": 12000}, token, 201)
    key = str(uuid.uuid4())
    match = f"payload::jsonb->>'correlationId'='{key}'"
    requested = f"from outbox_event where {match} and topic='leave.requested'"
    print("Arrêt du broker de démonstration", flush=True)
    compose("stop", "kafka")
    try:
        leave = http(LEAVES, "POST", {"employeeId": emp["id"], "type": "ANNUAL",
                     "startDate": "2027-06-01", "endDate": "2027-06-02"}, key, 202)
        assert leave["sagaPhase"] == "VALIDATING"
        # Wait beyond max.block.ms and delivery.timeout.ms to exercise the scheduled recovery.
        time.sleep(12)
        assert sql("leave_db", "select statut " + requested) == "0"
        print("HTTP 202, publication persistée en statut 0 pendant la panne", flush=True)
    finally:
        compose("start", "kafka")
    leave_id = leave["id"]
    resource = f"{LEAVES}/{leave_id}"
    wait_for(lambda: http(resource)["sagaPhase"] == "READY_FOR_DECISION", "réservation")
    assert sql("leave_db", "select statut " + requested) == "1"
    assert http(resource + "/approve", "PUT")["status"] == "APPROVED"
    approved = f"from outbox_event where {match} and topic='leave.approved' and statut=1"
    wait_for(lambda: sql("leave_db", "select count(*) " + approved) == "1", "ack approbation")
    payload = sql("leave_db", "select payload " + approved)
    event = json.loads(payload)
    event_id = event["eventId"]

    def marks(uid):
        return sql("notification_db", f"select count(*) from processed_event where event_id='{uid}'")

    def mails():
        return http(f"http://localhost:18025/api/v1/search?query=to:{email}")["messages_count"]

    wait_for(lambda: marks(event_id) == "1" and mails() == 1, "premier courriel")
    print("Reprise validée, approbation enregistrée, un e-mail reçu", flush=True)
    compose("restart", "notification-service")
    replay("leave.approved", leave_id, payload)
    # The second record on the same partition serves as a barrier and tests the business guard.
    event["eventId"] = str(uuid.uuid4())
    replay("leave.approved", leave_id, json.dumps(event))
    wait_for(lambda: marks(event["eventId"]) == "1", "consommation des deux rejeux")
    assert marks(event_id) == "1" and mails() == 1
    assert http(resource)["status"] == "APPROVED"
    assert sql("employee_db", f"select count(*) from leave_reservation where leave_id={leave_id} and not released") == "1"
    assert http(f"{EMPLOYEES}/{emp['id']}/leave-balance?year=2027")["remainingDays"] == 23
    print(f"Congé {leave_id} : deux rejeux après redémarrage, une réservation, un e-mail.")


if __name__ == "__main__":
    main()
