#!/usr/bin/env python3
"""End-to-end scenarios for every easygram sample, driven through the Telegram mock.

Each sample bot (see e2e/docker-compose.yml) is pointed at the mock instead of api.telegram.org.
A scenario injects updates as a Telegram user would (text, commands, callbacks, contacts, edits,
raw webhook posts), then asserts on the Bot API calls the bot makes back (sendMessage text,
reply_markup, setWebhook parameters, ...). Groups run in parallel; each group owns a bot token,
so their calls never mix.

Usage: python3 e2e/tests/run_e2e.py [--mock http://localhost:8081] [--only group,group] [--skip-restart]
Exit code: 0 when every scenario passes, 1 otherwise. Standard library only.
"""
import argparse
import concurrent.futures
import io
import json
import os
import subprocess
import sys
import threading
import time
import traceback
import urllib.parse

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mockclient import Mock, MockError, http_get  # noqa: E402

E2E_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
COMPOSE = ["docker", "compose", "-p", os.environ.get("E2E_PROJECT", "easygram-e2e"),
           "-f", os.path.join(E2E_DIR, "docker-compose.yml")]

TOKENS = {
    "longpolling": "1001:E2E-longpolling",
    "webhook": "1002:E2E-webhook",
    "chatstate": "1003:E2E-chatstate",
    "i18n": "1004:E2E-i18n",
    "rabbit": "1005:E2E-rabbit",
    "kafka": "1006:E2E-kafka",
    "linkedlist": "1007:E2E-linkedlist",
    "tracing": "1008:E2E-tracing",
}
WEBHOOK_SECRET = "e2e-webhook_secret"
UNKNOWN = "I don't know how to handle that. Try /help."

mock: Mock = None  # set in main()
SKIP_RESTART = False


# ── tiny test framework ─────────────────────────────────────────────────────────

GROUPS = {}  # group -> list of (name, fn)


def scenario(group):
    def register(fn):
        GROUPS.setdefault(group, []).append((fn.__name__, fn))
        return fn
    return register


class Skip(Exception):
    pass


_local = threading.local()


def log(msg):
    _local.buf.write(f"      {msg}\n")


def check(cond, msg):
    if not cond:
        raise AssertionError(msg)


def eq(actual, expected, what):
    if actual != expected:
        raise AssertionError(f"{what}:\n        expected: {expected!r}\n        actual:   {actual!r}")


# ── helpers ─────────────────────────────────────────────────────────────────────

def params(call):
    return call.get("params") or {}


def reply_markup(call):
    rm = params(call).get("reply_markup")
    return json.loads(rm) if isinstance(rm, str) else rm


def say(token, chat, text, **kw):
    """Sends text as the user and returns the call sequence to wait from."""
    since = mock.last_seq(token)
    mock.send_text(token, chat, text, **kw)
    return since


def reply_to(token, chat, text, timeout=20.0, **kw):
    """Sends text, waits for the first successful sendMessage to that chat, returns the call."""
    since = say(token, chat, text, **kw)
    return next_reply(token, chat, since, timeout)


def next_reply(token, chat, since, timeout=20.0, count=1):
    calls = mock.wait_calls(token, "sendMessage", chat_id=chat, since=since, count=count, timeout=timeout)
    ok = [c for c in calls if c["ok"]]
    if len(ok) < count:  # an injected error consumed one; wait for the successful retry
        def ok_calls():
            found = mock.calls(token, "sendMessage", chat_id=chat, since=since, count=100)
            good = [c for c in found if c["ok"]]
            return good if len(good) >= count else None
        ok = mock.wait_until(ok_calls, timeout=timeout, what=f"{count} successful sendMessage to {chat}")
    return ok[0] if count == 1 else ok[:count]


def assert_text(call, expected, what="reply text"):
    eq(params(call).get("text"), expected, what)


def compose(*args, check_rc=True, timeout=180):
    res = subprocess.run(COMPOSE + list(args), capture_output=True, text=True, timeout=timeout)
    if check_rc and res.returncode != 0:
        raise AssertionError(f"docker compose {' '.join(args)} failed: {res.stderr.strip()[-500:]}")
    return res.stdout


def container_started_at(service):
    cid = compose("ps", "-q", service).strip()
    out = subprocess.run(["docker", "inspect", "-f", "{{.State.StartedAt}}", cid],
                         capture_output=True, text=True).stdout.strip()
    return out


def service_logs(service, since=None):
    args = ["logs", "--no-log-prefix", "--no-color"]
    if since:
        args += ["--since", since]
    return compose(*args, service, check_rc=False)


def wait_ready(service, since=None, timeout=120.0):
    """Ready = the handler registry has been filled (the last step of bot startup)."""
    mock.wait_until(lambda: "Handler registration complete" in service_logs(service, since),
                    timeout=timeout, interval=1.0, what=f"{service} handler registration")


def restart_with_backlog(service, token, sends, wait_bot_seen=True):
    """Stops a bot, queues updates while it is down, starts it again.

    sends: callables that inject updates while the bot is stopped. Returns the call seq before.
    """
    if SKIP_RESTART:
        raise Skip("--skip-restart")
    compose("stop", "-t", "20", service)
    since = mock.last_seq(token)
    for send in sends:
        send()
    compose("start", service)
    return since


def unknown_methods(token):
    return sorted({c["method"] for c in mock.calls(token, count=10000) if not c.get("knownMethod", True)})


# ── longpolling-bot ─────────────────────────────────────────────────────────────

LP = TOKENS["longpolling"]
LP_START = ("Hello, {}! I am an echo bot. Send me any message and I will repeat it.\n\n"
            "Use /help to see available commands.")
LP_HELP = ("Available commands:\n/start — welcome message\n/help  — this help text\n\n"
           "Send any text message and I will echo it back.\n")


@scenario("longpolling")
def lp_startup_handshake():
    methods = [c["method"].lower() for c in mock.calls(LP, count=50)]
    check("getme" in methods, f"getMe not called at startup: {methods}")
    check("deletewebhook" in methods, f"deleteWebhook not called before polling: {methods}")


@scenario("longpolling")
def lp_commands_and_echo():
    assert_text(reply_to(LP, 1101, "/start", first_name="Alice"), LP_START.format("Alice"))
    assert_text(reply_to(LP, 1101, "/help", first_name="Alice"), LP_HELP)
    assert_text(reply_to(LP, 1101, "hello world", first_name="Alice"), "Alice said: hello world")
    assert_text(reply_to(LP, 1101, "/nosuchcommand", first_name="Alice"), UNKNOWN)
    eq(params(reply_to(LP, 1101, "ping", first_name="Alice")).get("chat_id"), "1101", "reply chat_id")


@scenario("longpolling")
def lp_command_variants():
    # A payload after the command still routes to it (deep links: /start <payload>).
    assert_text(reply_to(LP, 1102, "/start ref_42", first_name="Al"), LP_START.format("Al"))
    # Addressed to this bot (username from getMe) -> routed; addressed to another bot -> not /start.
    assert_text(reply_to(LP, 1102, "/start@mock_1001_bot", first_name="Al"), LP_START.format("Al"))
    assert_text(reply_to(LP, 1102, "/start@SomeOtherBot", first_name="Al"), UNKNOWN)


@scenario("longpolling")
def lp_callback_and_edit_fall_back_to_default():
    since = mock.last_seq(LP)
    user_msg_id = mock.send_text(LP, 1103, "hi", first_name="Cb")["message"]["message_id"]
    next_reply(LP, 1103, since)
    since = mock.last_seq(LP)
    mock.press(LP, 1103, "some:data", first_name="Cb")  # on the bot's latest message
    assert_text(next_reply(LP, 1103, since), UNKNOWN, "callback without handler -> default handler")
    since = mock.last_seq(LP)
    mock.send_text(LP, 1103, "hi (edited)", first_name="Cb", edit_message_id=user_msg_id)
    assert_text(next_reply(LP, 1103, since), UNKNOWN, "edited message -> default handler, same chat")


@scenario("longpolling")
def lp_api_400_is_swallowed():
    mock.inject_error(LP, "sendMessage", 400, description="Bad Request: chat not found")
    since = say(LP, 1104, "first", first_name="Err")
    failed = mock.wait_calls(LP, "sendMessage", chat_id=1104, since=since)[0]
    check(not failed["ok"] and failed["errorCode"] == 400, f"expected injected 400, got {failed}")
    assert_text(reply_to(LP, 1104, "second", first_name="Err"), "Err said: second",
                "bot keeps working after a 4xx")


@scenario("longpolling")
def lp_burst_many_chats():
    since = mock.last_seq(LP)
    expected = {}
    for i in range(30):
        chat = 1200 + i % 6
        mock.send_text(LP, chat, f"msg-{i}", first_name="U")
        expected.setdefault(chat, set()).add(f"U said: msg-{i}")
    for chat, texts in expected.items():
        got = {params(c)["text"] for c in mock.wait_calls(LP, "sendMessage", chat_id=chat, since=since,
                                                           count=len(texts))}
        eq(got, texts, f"echo replies for chat {chat}")


@scenario("longpolling")
def lp_updates_queued_while_down_are_handled_after_restart():
    since = restart_with_backlog("longpolling-bot", LP, [
        lambda: mock.send_text(LP, 1105, "/start", first_name="Late"),
        lambda: mock.send_text(LP, 1105, "queued text", first_name="Late"),
    ])
    replies = next_reply(LP, 1105, since, timeout=120, count=2)
    eq(sorted(params(c)["text"] for c in replies),
       sorted([LP_START.format("Late"), "Late said: queued text"]), "replies to the backlog")


# ── webhook-bot ─────────────────────────────────────────────────────────────────

WH = TOKENS["webhook"]
WH_START = ("Hello, {}! I am an echo bot using webhook. Send me any message and I will repeat it.\n\n"
            "Use /help to see available commands.")


def raw_update(update_id, chat, text, name="Raw"):
    return json.dumps({"update_id": update_id, "message": {
        "message_id": update_id, "date": int(time.time()), "text": text,
        "from": {"id": chat, "is_bot": False, "first_name": name},
        "chat": {"id": chat, "type": "private", "first_name": name}}})


@scenario("webhook")
def wh_registers_webhook_with_secret():
    calls = mock.calls(WH, "setWebhook", count=10)
    check(calls, "setWebhook was never called")
    p = params(calls[-1])
    eq(p.get("url"), "https://webhook-bot.e2e/webhook", "setWebhook url")
    eq(p.get("secret_token"), WEBHOOK_SECRET, "setWebhook secret_token")
    eq(str(p.get("max_connections")), "40", "setWebhook max_connections")


@scenario("webhook")
def wh_commands_and_echo():
    assert_text(reply_to(WH, 2101, "/start", first_name="Bob"), WH_START.format("Bob"))
    assert_text(reply_to(WH, 2101, "over the hook", first_name="Bob"), "Bob said: over the hook")
    assert_text(reply_to(WH, 2101, "/what", first_name="Bob"), UNKNOWN)


@scenario("webhook")
def wh_rejects_wrong_or_missing_secret():
    since = mock.last_seq(WH)
    eq(mock.webhook_send(WH, raw_update(910001, 2102, "forged"), secret_token="wrong")["status"], 401,
       "status for a wrong secret")
    eq(mock.webhook_send(WH, raw_update(910002, 2102, "forged"), secret_token="")["status"], 401,
       "status without the secret header")
    mock.expect_no_calls(WH, "sendMessage", chat_id=2102, since=since, within=2)
    eq(mock.webhook_send(WH, raw_update(910003, 2102, "genuine"))["status"], 200, "status with the secret")
    assert_text(next_reply(WH, 2102, since), "Raw said: genuine")


@scenario("webhook")
def wh_malformed_and_oversized_bodies():
    since = mock.last_seq(WH)
    eq(mock.webhook_send(WH, "{not json")["status"], 200, "malformed JSON is acknowledged (no retry storm)")
    big = raw_update(910004, 2103, "x" * (1024 * 1024 + 10))
    eq(mock.webhook_send(WH, big)["status"], 413, "body over 1 MiB")
    mock.expect_no_calls(WH, "sendMessage", chat_id=2103, since=since, within=2)


@scenario("webhook")
def wh_rate_limit_makes_telegram_redeliver():
    mock.inject_error(WH, "sendMessage", 429, retry_after=1, description="Too Many Requests: retry after 1")
    dseq = (mock.deliveries(WH, count=1000) or [{"seq": 0}])[-1]["seq"]
    since = say(WH, 2104, "rate limited", first_name="Rl")
    reply = next_reply(WH, 2104, since, timeout=30)
    assert_text(reply, "Rl said: rate limited")
    statuses = [d["status"] for d in mock.deliveries(WH, since=dseq, count=10)]
    check(statuses[:2] == [500, 200], f"expected first delivery 500 (429 rethrown) then 200, got {statuses}")


# ── chatstate-bot ───────────────────────────────────────────────────────────────

CS = TOKENS["chatstate"]
CS_KB_CANCEL = "❌ Cancel"


def kb_texts(call):
    rm = reply_markup(call) or {}
    return [b.get("text") for row in rm.get("keyboard", []) for b in row]


@scenario("chatstate")
def cs_full_registration_wizard():
    c = 3101
    status_none = "ℹ️ You have no active registration wizard. Use /register to start one."
    assert_text(reply_to(CS, c, "/status", first_name="Reg"), status_none)
    r = reply_to(CS, c, "/register", first_name="Reg")
    assert_text(r, "📝 Let's get you registered!\n\nStep 1/3 — What is your full name?")
    eq(kb_texts(r), [CS_KB_CANCEL], "keyboard after /register")
    assert_text(reply_to(CS, c, "/status", first_name="Reg"),
                "📝 Wizard in progress — waiting for your *name* (step 1/3).")
    r = reply_to(CS, c, "John Smith", first_name="Reg")
    assert_text(r, "✅ Name saved: *John Smith*\n\nStep 2/3 — How old are you? (enter a number)")
    eq(kb_texts(r), [CS_KB_CANCEL], "keyboard after name")
    assert_text(reply_to(CS, c, "abc", first_name="Reg"),
                "⚠️ That doesn't look like a number. Please enter your age as digits only.")
    assert_text(reply_to(CS, c, "200", first_name="Reg"), "⚠️ Please enter a valid age (1–120).")
    assert_text(reply_to(CS, c, "/status", first_name="Reg"),
                "📝 Wizard in progress — waiting for your *age* (step 2/3).")
    assert_text(reply_to(CS, c, " 30 ", first_name="Reg"),
                "✅ Age saved: *30*\n\nStep 3/3 — Which city do you live in?")
    r = reply_to(CS, c, "Tashkent", first_name="Reg")
    assert_text(r, "🎉 Registration complete!\n\nHere's what we have on file:\n• Name: (saved in step 1)\n"
                   "• Age:  (saved in step 2)\n• City: Tashkent\n\n"
                   "Use /status to see your registration state or /register to start over.\n")
    eq((reply_markup(r) or {}).get("remove_keyboard"), True, "keyboard removed on completion")
    assert_text(reply_to(CS, c, "/status", first_name="Reg"), status_none)


@scenario("chatstate")
def cs_cancel_paths():
    c = 3102
    assert_text(reply_to(CS, c, "/cancel"), "ℹ️ There is no active wizard to cancel.")
    reply_to(CS, c, "/register")
    r = reply_to(CS, c, CS_KB_CANCEL)
    assert_text(r, "🛑 Registration cancelled.")
    eq((reply_markup(r) or {}).get("remove_keyboard"), True, "cancel button removes the keyboard")
    assert_text(reply_to(CS, c, CS_KB_CANCEL),
                "I didn't understand that. Use /register to start, /status to check progress, or /cancel to stop.")
    reply_to(CS, c, "/register")
    reply_to(CS, c, "Jane")
    assert_text(reply_to(CS, c, "/cancel"), "❌ Registration wizard cancelled. Use /register to start again.")
    assert_text(reply_to(CS, c, "/status"),
                "ℹ️ You have no active registration wizard. Use /register to start one.")


@scenario("chatstate")
def cs_state_is_per_chat():
    reply_to(CS, 3103, "/register")
    assert_text(reply_to(CS, 3104, "/status"),
                "ℹ️ You have no active registration wizard. Use /register to start one.")
    assert_text(reply_to(CS, 3103, "/status"), "📝 Wizard in progress — waiting for your *name* (step 1/3).")
    reply_to(CS, 3103, "/cancel")


# ── i18n-registration-bot ───────────────────────────────────────────────────────

I18N = TOKENS["i18n"]
I18N_ACTUATOR = "http://localhost:18084/actuator"


@scenario("i18n")
def i18n_english_wizard_with_validation():
    c, kw = 4101, {"first_name": "Alice", "language_code": "en"}
    r = reply_to(I18N, c, "/start", **kw)
    check(params(r)["text"].startswith("👋 Welcome, Alice!\n\nI am a registration bot with full i18n support."),
          f"en welcome: {params(r)['text']!r}")
    r = reply_to(I18N, c, "/register", **kw)
    assert_text(r, "📝 Let’s get you registered!\n\nStep 1/3 — What is your full name?")
    eq(kb_texts(r), ["❌ Cancel"], "state keyboard for AWAITING_NAME")
    assert_text(reply_to(I18N, c, "A", **kw), "Length of name must be between 2 and 50",
                "@Size(message=name.limit) violation, resolved from the bundle")
    r = reply_to(I18N, c, "Alice Doe", **kw)
    assert_text(r, "✅ Name saved: Alice Doe\n\nStep 2/3 — Please enter your phone number.\n"
                   "Format: +XXXXXXXXXXXX (include country code)")
    rm = reply_markup(r) or {}
    eq(kb_texts(r), ["📱 Share phone number"], "phone keyboard")
    eq(rm["keyboard"][0][0].get("request_contact"), True, "phone button requests the contact")
    r = reply_to(I18N, c, "12345", **kw)
    assert_text(r, "⚠️ Invalid phone number. Please use international format, e.g. +998901234567")
    r = reply_to(I18N, c, "+998901234567", **kw)
    assert_text(r, "✅ Phone saved: +998901234567\n\nStep 3/3 — Which city do you live in?")
    eq(kb_texts(r), ["❌ Cancel"], "state keyboard for AWAITING_CITY")
    r = reply_to(I18N, c, "Samarkand", **kw)
    assert_text(r, "🎉 Registration complete!\n\nYour details:\n• Name:  (saved)\n• Phone: (saved)\n"
                   "• City:  Samarkand\n\nUse /register to update your profile.")
    eq((reply_markup(r) or {}).get("remove_keyboard"), True, "keyboard removed on completion")


@scenario("i18n")
def i18n_russian_contact_and_cancel_button():
    c, kw = 4102, {"first_name": "Иван", "language_code": "ru"}
    r = reply_to(I18N, c, "/register", **kw)
    assert_text(r, "📝 Начнём регистрацию!\n\nШаг 1/3 — Введите ваше полное имя:")
    eq(kb_texts(r), ["❌ Отмена"], "localized cancel button")
    reply_to(I18N, c, "Иван Петров", **kw)
    since = mock.last_seq(I18N)
    mock.send_text(I18N, c, None, contact={"phone_number": "+79001234567", "first_name": "Иван",
                                           "user_id": c}, **kw)
    r = next_reply(I18N, c, since)
    assert_text(r, "✅ Телефон сохранён: +79001234567\n\nШаг 3/3 — В каком городе вы живёте?")
    r = reply_to(I18N, c, "❌ Отмена", **kw)
    assert_text(r, "❌ Регистрация отменена. Для начала используйте /register.")
    eq((reply_markup(r) or {}).get("remove_keyboard"), True, "cancel removes the keyboard")
    assert_text(reply_to(I18N, c, "/status", **kw), "ℹ️ Активной регистрации нет. Начните с /register.")


@scenario("i18n")
def i18n_uzbek_and_fallback_locale():
    assert_text(reply_to(I18N, 4103, "/status", language_code="uz"),
                "ℹ️ Faol jarayon yo’q. Boshlash uchun /register.")
    # No bundle for German -> default locale (en).
    assert_text(reply_to(I18N, 4104, "/status", language_code="de"),
                "ℹ️ No active registration wizard. Use /register to start one.")


@scenario("i18n")
def i18n_actuator_health_and_metrics():
    status, body = http_get(I18N_ACTUATOR + "/health")
    eq(status, 200, "actuator health status")
    health = json.loads(body)
    eq(health.get("status"), "UP", "overall health")
    bot = (health.get("components") or {}).get("telegramBot") or (health.get("components") or {}).get("bot")
    check(bot is not None, f"no bot health component (core-observability): {list((health.get('components') or {}))}")
    eq(bot.get("status"), "UP", "bot health")
    status, prom = http_get(I18N_ACTUATOR + "/prometheus")
    check("easygram_update_seconds_count" in prom, "easygram.update timer missing from /actuator/prometheus")


# ── RabbitMQ pipeline ───────────────────────────────────────────────────────────

RB = TOKENS["rabbit"]


@scenario("rabbit")
def rabbit_producer_forwards_consumer_replies():
    assert_text(reply_to(RB, 5101, "/start", first_name="Carol"),
                "Hello, Carol! I receive updates from RabbitMQ and echo them back.")
    assert_text(reply_to(RB, 5101, "via rabbit", first_name="Carol"), "[rabbit] Carol said: via rabbit")
    texts = [params(c).get("text") or "" for c in mock.calls(RB, "sendMessage", count=1000)]
    leaked = [t for t in texts if "forwarded to the message broker" in t or t.startswith("Forwarded to broker")]
    eq(leaked, [], "forward-only producer must not run its local handlers")


@scenario("rabbit")
def rabbit_backlog_survives_consumer_restart():
    since = restart_with_backlog("rabbit-consumer-bot", RB, [
        lambda: time.sleep(1),
        lambda: mock.send_text(RB, 5102, "queued 1", first_name="Q"),
        lambda: mock.send_text(RB, 5102, "queued 2", first_name="Q"),
        lambda: time.sleep(3),  # let the producer publish both while the consumer is down
    ])
    replies = next_reply(RB, 5102, since, timeout=120, count=2)
    eq(sorted(params(c)["text"] for c in replies), ["[rabbit] Q said: queued 1", "[rabbit] Q said: queued 2"],
       "replies to messages published while the consumer was down")


# ── Kafka pipeline ──────────────────────────────────────────────────────────────

KF = TOKENS["kafka"]


@scenario("kafka")
def kafka_webhook_producer_to_consumer():
    assert_text(reply_to(KF, 6101, "/start", first_name="Dave"),
                "Hello, Dave! I receive updates from Kafka and echo them back.")
    assert_text(reply_to(KF, 6101, "via kafka", first_name="Dave"), "[kafka] Dave said: via kafka")
    statuses = {d["status"] for d in mock.deliveries(KF, count=1000)}
    eq(statuses - {200}, set(), "webhook producer acknowledges every delivery")


@scenario("kafka")
def kafka_consumer_retries_on_rate_limit():
    mock.inject_error(KF, "sendMessage", 429, retry_after=1, description="Too Many Requests: retry after 1")
    since = say(KF, 6102, "rate limited", first_name="Rl")
    calls = mock.wait_calls(KF, "sendMessage", chat_id=6102, since=since, count=2, timeout=40)
    eq([c["ok"] for c in calls[:2]], [False, True], "429 then a successful retry by the Kafka consumer")
    assert_text(calls[1], "[kafka] Rl said: rate limited")


@scenario("kafka")
def kafka_backlog_survives_consumer_restart():
    since = restart_with_backlog("kafka-consumer-bot", KF, [
        lambda: mock.send_text(KF, 6103, "queued 1", first_name="Q"),
        lambda: mock.send_text(KF, 6103, "queued 2", first_name="Q"),
        lambda: time.sleep(3),
    ])
    replies = next_reply(KF, 6103, since, timeout=120, count=2)
    eq(sorted(params(c)["text"] for c in replies), ["[kafka] Q said: queued 1", "[kafka] Q said: queued 2"],
       "replies to records published while the consumer was down")


# ── tracing pipeline (producer-bot → Kafka → tracing-bot) ───────────────────────

TR = TOKENS["tracing"]
TRACING_ACTUATOR = "http://localhost:18086/actuator"


@scenario("tracing")
def tracing_pipeline_replies():
    r = reply_to(TR, 8101, "/help", first_name="Eve")
    check(params(r)["text"].startswith("Available commands:\n/start — welcome + observability info"),
          f"tracing /help: {params(r)['text']!r}")
    assert_text(reply_to(TR, 8101, "trace me", first_name="Eve"), "[tracing] Eve said: trace me")


@scenario("tracing")
def tracing_metrics_health_and_spans():
    reply_to(TR, 8102, "span please", first_name="Sp")
    status, body = http_get(TRACING_ACTUATOR + "/health")
    eq(status, 200, "tracing-bot health status")
    comps = json.loads(body).get("components") or {}
    check(any(k in comps for k in ("telegramBot", "bot")), f"no bot health component: {list(comps)}")
    _, prom = http_get(TRACING_ACTUATOR + "/prometheus")
    check("easygram_update_seconds_count" in prom, "easygram.update timer missing on tracing-bot")

    def traces():
        # The update span is a child of the Kafka "receive" span, so search spans, not root names.
        traceql = '{ resource.service.name = "tracing-bot" && name = "easygram.update" }'
        q = urllib.parse.urlencode({"q": traceql, "limit": "20"})
        st, b = http_get(f"http://localhost:3200/api/search?{q}")
        return (json.loads(b).get("traces") or None) if st == 200 else None
    found = mock.wait_until(traces, timeout=40, interval=2, what="easygram.update spans in Tempo")
    log(f"{len(found)} trace(s) with an easygram.update span in Tempo (root: {found[0].get('rootTraceName')})")


# ── linkedlist-bot ──────────────────────────────────────────────────────────────

LL = TOKENS["linkedlist"]


@scenario("linkedlist")
def linkedlist_in_memory_queue_round_trip():
    assert_text(reply_to(LL, 7101, "/start", first_name="Frank", timeout=30),
                "Hello, Frank! I use an in-memory LinkedList as my message broker.")
    assert_text(reply_to(LL, 7101, "queued", first_name="Frank"), "[linkedlist] Frank said: queued")


# ── cross-cutting ───────────────────────────────────────────────────────────────

@scenario("zz-all")
def no_unknown_bot_api_methods_called():
    bad = {name: unknown_methods(tok) for name, tok in TOKENS.items()}
    eq({k: v for k, v in bad.items() if v}, {}, "Bot API methods the mock does not know")


# ── runner ──────────────────────────────────────────────────────────────────────

def run_group(group):
    results = []
    for name, fn in GROUPS[group]:
        _local.buf = io.StringIO()
        start = time.time()
        try:
            fn()
            outcome, detail = "PASS", ""
        except Skip as e:
            outcome, detail = "SKIP", str(e)
        except (AssertionError, MockError) as e:
            outcome, detail = "FAIL", str(e)
        except Exception:
            outcome, detail = "ERROR", traceback.format_exc()
        results.append((group, name, outcome, time.time() - start, detail, _local.buf.getvalue()))
    return results


def main():
    global mock, SKIP_RESTART
    ap = argparse.ArgumentParser()
    ap.add_argument("--mock", default=os.environ.get("MOCK_URL", "http://localhost:8081"))
    ap.add_argument("--only", default="")
    ap.add_argument("--skip-restart", action="store_true")
    args = ap.parse_args()
    mock, SKIP_RESTART = Mock(args.mock), args.skip_restart
    mock.wait_until(mock.healthy, timeout=60, what="telegram mock health")

    groups = [g for g in GROUPS if not args.only or g in args.only.split(",")]
    services = {"longpolling": ["longpolling-bot"], "webhook": ["webhook-bot"], "chatstate": ["chatstate-bot"],
                "i18n": ["i18n-registration-bot"], "rabbit": ["longpolling-as-producer", "rabbit-consumer-bot"],
                "kafka": ["webhook-as-producer", "kafka-consumer-bot"], "tracing": ["producer-bot", "tracing-bot"],
                "linkedlist": ["linkedlist-bot"]}
    _local.buf = io.StringIO()
    for g in groups:
        for svc in services.get(g, []):
            wait_ready(svc)

    started = time.time()
    parallel = [g for g in groups if not g.startswith("zz-")]
    results = []
    with concurrent.futures.ThreadPoolExecutor(max_workers=len(parallel) or 1) as pool:
        for res in pool.map(run_group, parallel):
            results.extend(res)
    for g in groups:
        if g.startswith("zz-"):
            results.extend(run_group(g))

    width = max(len(r[1]) for r in results)
    for group, name, outcome, secs, detail, out in results:
        print(f"[{outcome:5}] {group:11} {name:{width}}  {secs:5.1f}s")
        if out:
            print(out, end="")
        if detail and outcome != "PASS":
            print("      " + detail.replace("\n", "\n      "))
    counts = {o: sum(1 for r in results if r[2] == o) for o in ("PASS", "FAIL", "ERROR", "SKIP")}
    print(f"\n{len(results)} scenarios in {time.time() - started:.0f}s: "
          + ", ".join(f"{v} {k.lower()}" for k, v in counts.items() if v))
    return 0 if counts["FAIL"] == 0 and counts["ERROR"] == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
