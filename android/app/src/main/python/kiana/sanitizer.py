import re

SENSITIVE_HEADERS = {"authorization", "cookie", "set-cookie", "proxy-authorization", "x-api-key"}

def sanitize_url(url):
    return re.sub(
        r"([?&](?:token|key|auth|session|sid|password|passwd|access_token|refresh_token)=)[^&]+",
        r"\1[REDACTED]", url, flags=re.IGNORECASE
    )

def sanitize_headers(headers):
    return {k: "[REDACTED]" if k.lower() in SENSITIVE_HEADERS else v for k, v in headers.items()}

def sanitize_text(text):
    text = re.sub(r"\b1[3-9]\d{9}\b", "[手机号]", text)
    text = re.sub(r"\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b", "[邮箱]", text)
    text = re.sub(r"\b(?:\d{1,3}\.){3}\d{1,3}\b", "[IP]", text)
    return text
