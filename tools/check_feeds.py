"""Provjerava RSS izvore: status, broj članaka, ima li slika."""
import concurrent.futures
import re
import sys
import urllib.request

UA = ("Mozilla/5.0 (Linux; Android 16; Pixel 10 Pro) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36")


def check(line):
    name, url = line.split(None, 1)
    url = url.strip()
    try:
        req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept-Language": "hr,en;q=0.8"})
        with urllib.request.urlopen(req, timeout=25) as r:
            body = r.read(4_000_000).decode("utf-8", "replace")
            code, final = r.status, r.geturl()
        items = len(re.findall(r"<(?:item|entry)[\s>]", body)) + body.count('"objectID"')
        titles = re.findall(r'"title":"((?:[^"\\]|\\.)*)"', body)[:6]
        if titles:
            print(name, "TITLES", " | ".join(titles), flush=True)
        media = len(re.findall(r"<(?:media:content|media:thumbnail|enclosure)\b", body))
        imgs = len(re.findall(r"(?:&lt;|<)img\b", body))
        dates = re.findall(r"<(?:pubDate|published|updated|dc:date)>([^<]+)<", body)
        first = dates[0].strip() if dates else "-"
        moved = final if final != url else ""
        return f"{name}\tOK {code}\titems={items}\tmedia={media}\timg={imgs}\t{first}\t{moved}"
    except Exception as e:  # noqa: BLE001
        return f"{name}\tFAIL\t{type(e).__name__}: {e}"


lines = [l for l in open(sys.argv[1]).read().splitlines() if l.strip() and not l.startswith("#")]
with concurrent.futures.ThreadPoolExecutor(8) as ex:
    for out in ex.map(check, lines):
        print(out, flush=True)
