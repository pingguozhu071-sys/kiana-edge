import hashlib
from urllib.parse import urlparse, urlunparse, parse_qsl, urlencode

TRACKING_PARAMS = {
    "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
    "fbclid", "gclid", "ref", "spm", "session", "timestamp"
}

def normalize_url(url, keep_params=None):
    if keep_params is None:
        keep_params = set()
    parsed = urlparse(url)
    scheme = parsed.scheme.lower()
    hostname = parsed.hostname or parsed.netloc
    try:
        netloc = hostname.lower().encode("idna").decode()
    except Exception:
        netloc = hostname.lower()
    if parsed.port and not ((scheme == "http" and parsed.port == 80) or (scheme == "https" and parsed.port == 443)):
        netloc = f"{netloc}:{parsed.port}"
    path = parsed.path or "/"
    parts = [p for p in path.split('/') if p and p != '.']
    new_parts = []
    for p in parts:
        if p == '..' and new_parts:
            new_parts.pop()
        else:
            new_parts.append(p)
    path = '/' + '/'.join(new_parts) if new_parts else '/'
    query = parse_qsl(parsed.query, keep_blank_values=True)
    filtered = [(k, v) for k, v in query if k not in TRACKING_PARAMS or k in keep_params]
    filtered.sort()
    qs = urlencode(filtered)
    return urlunparse((scheme, netloc, path, parsed.params, qs, ""))

def url_hash(url):
    return hashlib.sha256(normalize_url(url).encode()).hexdigest()

def extract_domain(url):
    try:
        return urlparse(url).netloc.lower().encode("idna").decode()
    except Exception:
        return urlparse(url).netloc.lower()
