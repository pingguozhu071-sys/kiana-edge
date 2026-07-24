import json, hashlib, asyncio
from urllib.parse import urljoin, urlparse

try:
    from bs4 import BeautifulSoup
except ImportError:
    BeautifulSoup = None

try:
    import trafilatura
except ImportError:
    trafilatura = None

def extract_metadata(html, url):
    data = {
        "url": url,
        "title": "",
        "description": "",
        "author": "",
        "date": "",
        "text": "",
        "canonical": None,
        "json_ld": [],
        "og": {},
        "images": [],
        "links": {"internal": [], "external": []},
        "videos": [],
        "torrents": [],
    }
    if not BeautifulSoup:
        return data
    soup = BeautifulSoup(html, "lxml")

    for ld in soup.find_all("script", type="application/ld+json"):
        try:
            data["json_ld"].append(json.loads(ld.string))
        except Exception:
            pass

    for meta in soup.find_all("meta"):
        if meta.get("property", "").startswith("og:"):
            data["og"][meta["property"][3:]] = meta.get("content", "")

    data["title"] = soup.title.string.strip() if soup.title and soup.title.string else ""

    canonical = soup.find("link", rel="canonical")
    if canonical:
        data["canonical"] = urljoin(url, canonical.get("href"))

    desc = soup.find("meta", attrs={"name": "description"})
    if desc:
        data["description"] = desc.get("content", "")

    author = soup.find("meta", attrs={"name": "author"})
    if author:
        data["author"] = author.get("content", "")

    date = soup.find("meta", attrs={"name": "date"})
    if date:
        data["date"] = date.get("content", "")

    if trafilatura:
        try:
            extracted = trafilatura.extract(html, output_format="json", url=url)
            if extracted:
                data["text"] = json.loads(extracted).get("text", "")
        except Exception:
            pass

    if not data["text"]:
        main = soup.find("article") or soup.find("main") or soup
        data["text"] = main.get_text(separator=" ", strip=True)[:5000]

    for img in soup.find_all("img", src=True):
        data["images"].append(urljoin(url, img["src"]))

    for video in soup.find_all("video"):
        for src in video.find_all("src"):
            data["videos"].append(urljoin(url, src.get("src")))

    base_host = urlparse(url).netloc.lower()
    for a in soup.find_all("a", href=True):
        href = urljoin(url, a["href"])
        if href.startswith("magnet:") or href.endswith(".torrent"):
            data["torrents"].append(href)
        parsed = urlparse(href)
        if parsed.scheme not in ("http", "https"):
            continue
        if parsed.netloc.lower() == base_host:
            data["links"]["internal"].append(href)
        else:
            data["links"]["external"].append(href)

    return data

def compute_content_hash(text):
    return hashlib.sha256(text.encode()).hexdigest()

async def extract_metadata_async(html, url):
    return await asyncio.to_thread(extract_metadata, html, url)
