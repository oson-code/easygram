"""Client for the Telegram mock server's control API (/mock/**). Standard library only."""
import json
import time
import urllib.error
import urllib.parse
import urllib.request


class MockError(AssertionError):
    pass


class Mock:
    def __init__(self, base_url):
        self.base = base_url.rstrip("/")

    # ── HTTP plumbing ────────────────────────────────────────────────────────────
    def _req(self, method, path, body=None, params=None, timeout=70):
        url = self.base + path
        if params:
            url += "?" + urllib.parse.urlencode({k: v for k, v in params.items() if v is not None})
        data = json.dumps(body).encode() if body is not None else None
        req = urllib.request.Request(url, data=data, method=method,
                                     headers={"Content-Type": "application/json"})
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                raw = resp.read()
                return json.loads(raw) if raw else None
        except urllib.error.HTTPError as e:
            raise MockError(f"{method} {path} -> HTTP {e.code}: {e.read().decode(errors='replace')}")

    @staticmethod
    def _bot(token):
        return "/mock/bots/" + urllib.parse.quote(token, safe=":")

    def healthy(self):
        try:
            return self._req("GET", "/mock/health", timeout=3)["status"] == "UP"
        except Exception:
            return False

    def bot(self, token):
        return self._req("GET", self._bot(token))

    def configure_bot(self, token, username=None, first_name=None):
        return self._req("PUT", self._bot(token), {"username": username, "firstName": first_name})

    def reset(self):
        return self._req("POST", "/mock/reset")

    # ── injecting updates ────────────────────────────────────────────────────────
    def send_text(self, token, chat_id, text, **kw):
        """kw: user_id, first_name, last_name, username, language_code, contact, location, edit_message_id"""
        body = {"chatId": chat_id, "text": text}
        body.update({_camel(k): v for k, v in kw.items()})
        return self._req("POST", self._bot(token) + "/messages", body)

    def press(self, token, chat_id, data, message_id=None, inline=False, **kw):
        body = {"chatId": chat_id, "data": data, "messageId": message_id, "inline": inline}
        body.update({_camel(k): v for k, v in kw.items()})
        return self._req("POST", self._bot(token) + "/callbacks", body)

    def send_update(self, token, update):
        return self._req("POST", self._bot(token) + "/updates", update)

    # ── inspecting ───────────────────────────────────────────────────────────────
    def last_seq(self, token):
        return self.bot(token)["lastCallSeq"]

    def calls(self, token, method=None, chat_id=None, since=0, count=1, wait=0.0):
        res = self._req("GET", self._bot(token) + "/calls",
                        params={"method": method, "chatId": chat_id, "since": since,
                                "count": count, "waitMs": int(wait * 1000)},
                        timeout=wait + 30)
        return res["calls"]

    def wait_calls(self, token, method, chat_id=None, since=0, count=1, timeout=20.0):
        found = self.calls(token, method, chat_id, since, count, timeout)
        if len(found) < count:
            recent = self.calls(token, since=since, count=1000)
            raise MockError(f"expected {count} {method} call(s) for chat {chat_id} within {timeout}s, "
                            f"got {len(found)}; calls since #{since}: "
                            + json.dumps([_brief(c) for c in recent], ensure_ascii=False))
        return found

    def expect_no_calls(self, token, method, chat_id=None, since=0, within=3.0):
        found = self.calls(token, method, chat_id, since, 1, within)
        if found:
            raise MockError(f"expected no {method} for chat {chat_id}, got: "
                            + json.dumps([_brief(c) for c in found], ensure_ascii=False))

    def chat_messages(self, token, chat_id):
        return self._req("GET", f"{self._bot(token)}/chats/{chat_id}/messages")

    # ── errors / webhook ─────────────────────────────────────────────────────────
    def inject_error(self, token, method, code, times=1, retry_after=None, description=None):
        return self._req("POST", self._bot(token) + "/errors",
                         {"method": method, "errorCode": code, "times": times,
                          "retryAfter": retry_after, "description": description})

    def clear_errors(self, token):
        return self._req("DELETE", self._bot(token) + "/errors")

    def deliveries(self, token, since=0, count=1, wait=0.0):
        return self._req("GET", self._bot(token) + "/webhook/deliveries",
                         params={"since": since, "count": count, "waitMs": int(wait * 1000)},
                         timeout=wait + 30)["deliveries"]

    def webhook_send(self, token, body, secret_token=None):
        return self._req("POST", self._bot(token) + "/webhook/send",
                         {"body": body, "secretToken": secret_token})

    def wait_until(self, predicate, timeout=30.0, interval=0.5, what="condition"):
        deadline = time.time() + timeout
        last = None
        while time.time() < deadline:
            try:
                last = predicate()
                if last:
                    return last
            except Exception as e:  # keep polling through transient errors
                last = e
            time.sleep(interval)
        raise MockError(f"timed out after {timeout}s waiting for {what} (last: {last})")


def _camel(name):
    head, *rest = name.split("_")
    return head + "".join(p.title() for p in rest)


def _brief(call):
    p = call.get("params", {})
    return {k: v for k, v in {
        "seq": call.get("seq"), "method": call.get("method"), "ok": call.get("ok"),
        "error": call.get("errorCode"), "chat_id": p.get("chat_id"),
        "text": (str(p.get("text"))[:80] if p.get("text") is not None else None),
    }.items() if v is not None}


def http_get(url, timeout=5):
    """GET returning (status, body-text) — used for actuator/health checks of the bots."""
    try:
        with urllib.request.urlopen(url, timeout=timeout) as resp:
            return resp.status, resp.read().decode(errors="replace")
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode(errors="replace")
    except Exception as e:
        return -1, str(e)
