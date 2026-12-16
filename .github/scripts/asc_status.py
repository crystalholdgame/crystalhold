#!/usr/bin/env python3
"""Read-only: where is the newest iOS build in App Store Connect / TestFlight, and which tester groups can get it?
Uses the same App Store Connect API key the iOS upload uses. Prints no secrets and no tester e-mail addresses."""
import json
import os
import re
import textwrap
import time
import urllib.error
import urllib.parse
import urllib.request

import jwt

APP = "6841475378"
key_id = re.sub(r"\s", "", os.environ["ASC_KEY_ID"])
issuer = re.sub(r"\s", "", os.environ["ASC_ISSUER_ID"])
body = re.sub(r"-----[A-Z ]*-----|\s", "", os.environ["ASC_KEY_P8"])
pem = "-----BEGIN PRIVATE KEY-----\n" + "\n".join(textwrap.wrap(body, 64)) + "\n-----END PRIVATE KEY-----\n"
now = int(time.time())
token = jwt.encode({"iss": issuer, "iat": now, "exp": now + 900, "aud": "appstoreconnect-v1"}, pem,
                   algorithm="ES256", headers={"kid": key_id, "typ": "JWT"})


def api(path, **params):
    url = "https://api.appstoreconnect.apple.com" + path + (("?" + urllib.parse.urlencode(params)) if params else "")
    req = urllib.request.Request(url, headers={"Authorization": "Bearer " + token})
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            return json.load(r)
    except urllib.error.HTTPError as e:
        print("HTTP", e.code, path, e.read().decode()[:400])
        return None


print("== newest builds ==")
d = api("/v1/builds", **{"filter[app]": APP, "sort": "-uploadedDate", "limit": "6",
                          "include": "buildBetaDetail,preReleaseVersion"})
if d:
    inc = {(i["type"], i["id"]): i for i in d.get("included", [])}
    for b in d["data"]:
        a = b["attributes"]
        pre = inc.get(("preReleaseVersions", (b["relationships"]["preReleaseVersion"]["data"] or {}).get("id")), {})
        det = inc.get(("buildBetaDetails", (b["relationships"]["buildBetaDetail"]["data"] or {}).get("id")), {})
        print("build %-4s version %-7s uploaded %s | processing=%s expired=%s | internal=%s external=%s | autoNotify=%s" % (
            a.get("version"), pre.get("attributes", {}).get("version"), a.get("uploadedDate", "")[:16],
            a.get("processingState"), a.get("expired"),
            det.get("attributes", {}).get("internalBuildState"), det.get("attributes", {}).get("externalBuildState"),
            det.get("attributes", {}).get("autoNotifyEnabled")))

print("\n== tester groups ==")
g = api("/v1/apps/%s/betaGroups" % APP, limit="50")
for grp in (g or {}).get("data", []):
    a = grp["attributes"]
    gid = grp["id"]
    testers = api("/v1/betaGroups/%s/betaTesters" % gid, limit="200")
    builds = api("/v1/betaGroups/%s/builds" % gid, limit="10", sort="-uploadedDate")
    print("group %r internal=%s allBuilds=%s publicLink=%s | testers=%s | builds in group: %s" % (
        a.get("name"), a.get("isInternalGroup"), a.get("hasAccessToAllBuilds"), a.get("publicLinkEnabled"),
        len((testers or {}).get("data", [])),
        [x["attributes"]["version"] for x in (builds or {}).get("data", [])]))

print("\n== App Store versions (read-only) ==")
v = api("/v1/apps/%s/appStoreVersions" % APP, **{"limit": "10"})
for x in (v or {}).get("data", []):
    a = x["attributes"]
    print("version %-8s platform=%s state=%s release=%s created=%s" % (
        a.get("versionString"), a.get("platform"), a.get("appStoreState"), a.get("releaseType"),
        (a.get("createdDate") or "")[:16]))
r = api("/v1/apps/%s/reviewSubmissions" % APP, **{"limit": "10"})
for x in (r or {}).get("data", []):
    a = x["attributes"]
    print("submission state=%s submitted=%s platform=%s" % (a.get("state"), (a.get("submittedDate") or "")[:16], a.get("platform")))
