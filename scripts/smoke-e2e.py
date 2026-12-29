# Docs: https://github.com/HeChiMoon/silver-escort-platform/wiki/Code-Notes#smoke-e2e
import argparse
import base64
import hashlib
import json
import os
import queue
import re
import sys
import threading
import uuid
from datetime import datetime, timedelta, timezone
from decimal import Decimal
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode, urlsplit
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener

API = "/api/v1"
HOSPITALS = {"浙大一院庆春院区", "浙大二院解放路院区", "邵逸夫医院庆春院区", "浙江省人民医院朝晖院区"}
PNG = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGNQ6ngHAAJoAZlf4lN8AAAAAElFTkSuQmCC")


class CheckError(Exception):
    pass


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


HTTP = build_opener(ProxyHandler({}), NoRedirect())


def require(condition, reason):
    if not condition:
        raise CheckError(reason)


def endpoint(value, allow_remote=False):
    try:
        parts = urlsplit(value.rstrip("/"))
        if (parts.scheme in ("http", "https") and (allow_remote or parts.hostname in ("127.0.0.1", "localhost", "::1"))
                and not any((parts.username, parts.password, parts.path, parts.query, parts.fragment))
                and (parts.port is None or 1 <= parts.port <= 65535)):
            return parts.geturl()
    except ValueError:
        pass
    raise argparse.ArgumentTypeError("expected a loopback HTTP(S) origin")


def http(origin, path, *, method="GET", token=None, payload=None, headers=None, status=200):
    request_headers = dict(headers or {})
    if token:
        request_headers["Authorization"] = f"Bearer {token}"
    if payload is not None and not isinstance(payload, bytes):
        request_headers["Content-Type"] = "application/json"
        payload = json.dumps(payload).encode()
    label = f"{method} {origin}{path.split('?')[0]}"
    try:
        response = HTTP.open(Request(origin + path, payload, request_headers, method=method), timeout=10)
    except HTTPError as error:
        response = error
    except (URLError, OSError) as error:
        raise CheckError(f"{label}: {type(error).__name__}") from None
    with response:
        require(response.code == status, f"{label}: expected HTTP {status}, got {response.code}")
        return response.read(), response.headers.get_content_type()


def api(origin, path, *, code=0, **kwargs):
    raw, media = http(origin, API + path, **kwargs)
    require(media == "application/json", f"{path}: expected JSON envelope")
    envelope = json.loads(raw, parse_float=Decimal)
    require(envelope.get("code") == code, f"{path}: expected business code {code}, got {envelope.get('code')}")
    return envelope.get("data")


def post(origin, path, **kwargs):
    return api(origin, path, method="POST", **kwargs)


def jwt(data, role):
    require(data["tokenType"] == "Bearer" and data["expiresInSeconds"] > 0 and data["user"]["role"] == role
            and re.fullmatch(r"[\w-]+\.[\w-]+\.[\w-]+", data["accessToken"]), "invalid auth contract")
    return data["accessToken"]


def login(origin, username, role):
    password = os.environ.get("SILVER_ESCORT_SMOKE_PASSWORD") or "Silver@2026"
    data = post(origin, "/auth/login", payload={"username": username, "password": password})
    require(data["user"]["username"] == username, "login returned wrong account")
    return jwt(data, role)


def check_sse(origin, order, ticket):
    result = queue.Queue()

    def read_frame():
        try:
            path = f"{API}{order}/stream?" + urlencode({"ticket": ticket})
            request = Request(origin + path, headers={"Accept": "text/event-stream"})
            with HTTP.open(request, timeout=5) as response:
                require(response.status == 200 and response.headers.get_content_type() == "text/event-stream",
                        "SSE status or content type")
                event, data = None, []
                for line in response:
                    line = line.decode().rstrip("\r\n")
                    if line.startswith("event:"):
                        event = line[6:].strip()
                    elif line.startswith("data:"):
                        data.append(line[5:].lstrip())
                    elif not line and (event or data):
                        frame = json.loads("\n".join(data))
                        result.put(event == "ORDER_SNAPSHOT" and frame["orderId"] == int(order.rsplit("/", 1)[1]))
                        return
            result.put(False)
        except Exception:
            result.put(False)

    threading.Thread(target=read_frame, daemon=True).start()
    try:
        require(result.get(timeout=5), "admin proxy did not return ORDER_SNAPSHOT SSE frame")
    except queue.Empty:
        raise CheckError("admin proxy SSE snapshot exceeded 5 seconds") from None


def run(backend, admin, client, gateway=None, skip_wechat_mock=False):
    def html(origin, marker, path="/"):
        raw, media = http(origin, path)
        require(media == "text/html" and marker in raw, f"{origin}: unexpected frontend HTML")

    if gateway:
        html(gateway, b'id="app"')
        html(gateway, "银发陪诊".encode(), "/admin/")
        for path in ("/swagger-ui/index.html", "/v3/api-docs"):
            http(gateway, path, status=404)
        print("[PASS] gateway: client/admin HTML and blocked API docs", flush=True)
    else:
        health = json.loads(http(backend, "/actuator/health")[0])
        spec = json.loads(http(backend, "/v3/api-docs")[0])
        require(health["status"] == "UP" and len(spec["paths"]) >= 35, "backend health/OpenAPI threshold")
        print(f"[PASS] backend: UP; {len(spec['paths'])} OpenAPI paths", flush=True)

        html(admin, "银发陪诊".encode())
    operator = login(admin, "admin", "ADMIN")
    summary = api(admin, "/admin/dashboard/summary", token=operator)
    require(HOSPITALS <= {row["hospitalName"] for row in summary["hospitalOrderCounts"]}, "missing Hangzhou seeds")
    escorts = api(admin, "/admin/escorts", token=operator)
    require(isinstance(escorts["records"], list) and escorts["total"] >= 2, "missing seeded escort profiles")
    post(admin, "/admin/patrol/run", token=operator)
    require(post(admin, "/admin/patrol/run", token=operator)["totalCreated"] == 0, "second patrol created alerts")
    require(isinstance(api(admin, "/admin/audit-logs", token=operator)["records"], list), "invalid audit page")
    print("[PASS] admin proxy: login, Hangzhou dashboard, escorts, patrol replay, audit logs", flush=True)

    html(client, b'id="app"')
    family = login(client, "family_hangzhou", "FAMILY")
    escort = login(client, "escort_zhang", "ESCORT")
    pending = login(client, "escort_pending", "ESCORT")
    run_id = uuid.uuid4().hex
    if not skip_wechat_mock:
        wechat = post(client, "/auth/wechat-login", payload={"code": f"mock:{run_id}", "displayName": "Smoke WeChat", "role": "FAMILY"})
        mock_jwt = jwt(wechat, "FAMILY")
        require(api(client, "/auth/me", token=mock_jwt)["userId"] == wechat["user"]["userId"], "mock JWT rejected")
        print("[PASS] H5 proxy: three seeded logins and usable WeChat mock JWT", flush=True)
    else:
        print("[SKIP] WeChat mock requested to be skipped", flush=True)

    hall = "/orders/hall"
    api(client, hall, token=pending, status=403, code=40302)
    elder = api(client, "/elders", token=family)[0]
    appointment = datetime.now(timezone(timedelta(hours=8))).replace(microsecond=0, tzinfo=None) + timedelta(days=1)
    payload = {"elderId": elder["id"], "hospitalName": "浙大一院庆春院区", "hospitalCampus": "庆春院区",
               "departmentName": "Demo outpatient", "packageType": "HALF_DAY", "appointmentTime": appointment.isoformat(),
               "serviceNote": f"Smoke {run_id}"}
    headers = {"Idempotency-Key": run_id}
    created = post(client, "/orders", token=family, payload=payload, headers=headers)
    replay = post(client, "/orders", token=family, payload=payload, headers=headers)
    order_id = created["orderId"]
    require(order_id > 0 and replay["orderId"] == order_id, "create replay returned a different order")
    print(f"[PASS] H5 proxy: create/replay orderId={order_id}", flush=True)

    hall_row = None
    for page in range(1, 101):
        batch = api(client, f"{hall}?page={page}&size=100", token=escort)
        hall_row = next((row for row in batch["records"] if row["orderId"] == order_id), None)
        if hall_row is not None or page * 100 >= batch["total"]:
            break
    require(hall_row is not None, "new order missing from approved escort hall")
    mask = hall_row.get("elderPhoneMasked") or ""
    require(mask == elder["phoneMasked"] and "*" in mask
            and not {"elderPhone", "emergencyContactPhone"}.intersection(hall_row), "hall mask contract")
    require(not any(phone and phone in json.dumps(hall_row, default=str) for phone in
                    (elder.get("phone"), elder.get("emergencyContactPhone"))), "hall leaked a raw phone")
    print("[PASS] H5 proxy: pending escort denied (40302); approved hall masks contact info", flush=True)

    order = f"/orders/{order_id}"
    require(post(client, order + "/grab", token=escort)["status"] == "ACCEPTED", "grab state")
    boundary = f"smoke-{run_id}"
    multipart = (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="smoke.png"\r\n'
                 'Content-Type: image/png\r\n\r\n').encode() + PNG + f"\r\n--{boundary}--\r\n".encode()
    upload = post(client, "/files/upload", token=escort, payload=multipart,
                  headers={"Content-Type": f"multipart/form-data; boundary={boundary}"})
    file_url, photo_sha = upload["url"], upload["sha256"]
    require(re.fullmatch(r"/api/v1/files/[\w.-]+\.png", file_url) and photo_sha == hashlib.sha256(PNG).hexdigest(),
            "unexpected uploaded file URL or SHA-256")
    http(client, file_url, token=family, status=403)

    def milestone(kind, **fields):
        data = post(client, order + "/milestones", token=escort, payload={"milestoneType": kind, **fields})
        require(data["milestoneType"] == kind, f"wrong milestone: {kind}")
        return data["id"]

    arrived = milestone("ARRIVED", photoUrl=file_url, photoSha256=photo_sha)
    file_name = file_url.rsplit("/", 1)[1]
    http(client, file_url + "?" + urlencode({"token": escort}), status=401)
    file_ticket = api(client, "/auth/resource-tickets", token=escort,
                      method="POST", payload={"resourceType": "FILE", "resourceId": file_name})
    for _ in range(2):
        require(http(client, file_url + "?" + urlencode({"ticket": file_ticket["ticket"]})) == (PNG, "image/png"),
                "FILE ticket did not download attached PNG")
    wrong_raw, _ = http(client, f"/api/v1/files/wrong-{file_name}?ticket={file_ticket['ticket']}", status=401)
    require(json.loads(wrong_raw).get("code") == 40103, "mismatched FILE ticket was not rejected as 40103")
    met = milestone("ELDER_MET")
    finished = milestone("ESCORT_FINISHED")
    delta = api(client, f"{order}/milestones/incremental?afterId={arrived}", token=family)
    require([(row["id"], row["milestoneType"]) for row in delta["milestones"]]
            == [(met, "ELDER_MET"), (finished, "ESCORT_FINISHED")]
            and delta["latestMilestoneId"] == finished and delta["hasMore"] is False, "wrong incremental delta")
    print("[PASS] H5 proxy: grab, PNG access 403 -> 200, exact milestone delta", flush=True)

    for message_type, content in (("CHECKLIST", "Bring the referral"), ("MEETUP", "Meet at the east entrance")):
        posted = post(client, order + "/messages", token=escort,
                      payload={"messageType": message_type, "content": content})
        require(posted["messageType"] == message_type, "wrong order message type")
    page = api(client, order + "/messages?afterId=0", token=family)
    require([row["messageType"] for row in page["messages"]][-2:] == ["CHECKLIST", "MEETUP"], "order message page missing posts")

    legacy_sse, _ = http(admin, f"/api/v1{order}/stream?token={family}", status=401)
    legacy_pdf, _ = http(admin, f"/api/v1{order}/evidence-report.pdf?token={family}", status=401)
    require(json.loads(legacy_sse).get("code") != 0 and json.loads(legacy_pdf).get("code") != 0,
            "legacy token query unexpectedly authorized")
    stream_ticket = api(admin, "/auth/resource-tickets", token=operator,
                        method="POST", payload={"resourceType": "ORDER_STREAM", "resourceId": str(order_id)})
    check_sse(admin, order, stream_ticket["ticket"])
    replay, _ = http(admin, f"/api/v1{order}/stream?ticket={stream_ticket['ticket']}", status=401)
    require(json.loads(replay).get("code") == 40103, "consumed ORDER_STREAM ticket replay was not rejected")
    pdf_ticket = api(admin, "/auth/resource-tickets", token=operator,
                     method="POST", payload={"resourceType": "EVIDENCE_PDF", "resourceId": str(order_id)})
    pdf, media = http(admin, f"/api/v1{order}/evidence-report.pdf?ticket={pdf_ticket['ticket']}")
    require(media == "application/pdf" and len(pdf) >= 1024 and pdf.startswith(b"%PDF-"), "invalid evidence PDF download")
    print("[PASS] Stage 4: ticketed PNG, messages, one-use SSE, and PDF export", flush=True)
    finish(client, admin, order, family, escort, operator, file_url, photo_sha)


def finish(client, admin, order, family, escort, operator, file_url, photo_sha):
    custody = order + "/custody-items"
    item = post(client, custody, token=escort, payload={"itemType": "MEDICAL_INSURANCE_CARD", "itemName": "Demo card",
                                                       "handoverPhotoUrl": file_url, "handoverPhotoSha256": photo_sha})
    item_path = f"{custody}/{item['id']}"
    require(item["status"] == "PENDING_HANDOVER" and re.fullmatch(r"[0-9]{6}", item["handoverCode"]), "handover issuance")
    held = post(client, item_path + "/confirm-handover", token=family, payload={"handoverCode": item["handoverCode"]})
    require(held["status"] == "IN_CUSTODY", "handover state")
    post(client, order + "/complete", token=escort, status=409, code=40904)
    charges = order + "/extra-charges"
    charge = post(client, charges, token=escort,
                  payload={"amount": 50.00, "reason": "Demo extra time", "evidencePhotoUrl": file_url})
    require(charge["status"] == "PENDING" and charge["amount"] == Decimal("50.00"), "charge submission")
    approved = post(client, f"{charges}/{charge['id']}/approve", token=family, payload={"reviewRemark": "Agreed"})
    billed = api(client, order, token=family)
    require(approved["status"] == "APPROVED" and billed["extraAmount"] == Decimal("50.00")
            and billed["totalAmount"] == billed["baseAmount"] + Decimal("50.00"), "charge approval totals")
    returning = post(client, item_path + "/request-return", token=escort, payload={"photoUrl": file_url, "photoSha256": photo_sha})
    require(returning["status"] == "IN_CUSTODY" and re.fullmatch(r"[0-9]{6}", returning["returnCode"]), "return issuance")
    returned = post(client, item_path + "/confirm-return", token=family, payload={"returnCode": returning["returnCode"]})
    require(returned["status"] == "RETURNED", "return state")
    require(post(client, order + "/complete", token=escort)["status"] == "COMPLETED", "completion state")
    require(post(client, order + "/rate", token=family, payload={"score": 5})["ratingScore"] == 5, "rating state")
    chain = api(admin, order + "/custody-chain/verify", token=operator)
    require(chain["valid"] is True and chain["totalBlocks"] == 4, "admin custody chain verification")
    print("[PASS] custody handover, 40904, 50.00 approval, return, completion, rating, four-block admin verification", flush=True)


def main():
    parser = argparse.ArgumentParser(description="Run mutating acceptance checks against a seeded stack.")
    parser.add_argument("--backend-url", type=endpoint, default="http://127.0.0.1:18080")
    parser.add_argument("--admin-url", type=endpoint, default="http://127.0.0.1:5173")
    parser.add_argument("--client-url", type=endpoint, default="http://127.0.0.1:5174")
    parser.add_argument("--gateway-url")
    parser.add_argument("--allow-remote", action="store_true")
    parser.add_argument("--skip-wechat-mock", action="store_true")
    args = parser.parse_args()
    try:
        if args.gateway_url:
            gateway_url = endpoint(args.gateway_url, allow_remote=args.allow_remote)
            run(gateway_url, gateway_url, gateway_url, gateway=gateway_url, skip_wechat_mock=args.skip_wechat_mock)
        else:
            run(args.backend_url, args.admin_url, args.client_url, skip_wechat_mock=args.skip_wechat_mock)

    except CheckError as error:
        print(f"[FAIL] {error}", file=sys.stderr)
        return 1
    except (KeyError, IndexError, TypeError, ValueError, OSError) as error:
        print(f"[FAIL] unexpected response or transport error: {type(error).__name__}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
