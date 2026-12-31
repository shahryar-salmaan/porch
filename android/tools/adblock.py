#!/usr/bin/env python3
"""Makes the Browser's list of ad and tracker sites: app/src/main/assets/adblock.txt

    git clone --depth 1 https://github.com/StevenBlack/hosts /somewhere
    python3 tools/adblock.py /somewhere

StevenBlack's collection brings lists of several people together, each with its own licence. Only those that anyone
may use in an app are taken (MIT and Creative Commons Attribution). Left out on purpose: mvps.org and someonewhocares.org
(not for commercial use), KADhosts (share-alike) and yoyo.org (no clear licence). Never add those, or lists under the GPL.
"""
import re, sys, pathlib

TAKE = ["StevenBlack", "UncheckyAds", "add.2o7Net", "add.Dead", "add.Risk", "add.Spam", "hostsVN", "adaway.org", "tiuxo"]
# The big ones whole: the lists name their many small addresses one by one.
WHOLE = """2mdn.net adcolony.com adform.net adnxs.com adroll.com adsafeprotected.com adskeeper.co.uk adskeeper.com adsterra.com adsrvr.org
amazon-adsystem.com appsflyer.com bidswitch.net casalemedia.com chartbeat.com chartbeat.net clickadu.com contextweb.com crwdcntrl.net criteo.com criteo.net
demdex.net doubleclick.net doubleverify.com exoclick.com exosrv.com google-analytics.com googleadservices.com googlesyndication.com googletagservices.com
gumgum.com hilltopads.com hilltopads.net hotjar.com hotjar.io indexww.com inmobi.com juicyads.com krxd.net lijit.com media.net mgid.com moatads.com onclickads.net
openx.net outbrain.com popads.net popcash.net propellerads.com pubmatic.com quantserve.com revcontent.com rlcdn.com rubiconproject.com scorecardresearch.com
serving-sys.com sharethrough.com smartadserver.com spotxchange.com taboola.com teads.tv trafficjunky.net triplelift.com unityads.unity3d.com vungle.com yieldmo.com zedo.com""".split()
# Real places people open, or things pages need to work: never blocked, whatever a list says.
KEEP = """porch.bd workers.dev supabase.co google.com www.google.com facebook.com www.facebook.com youtube.com www.youtube.com t.co bit.ly
translate.google.com fonts.googleapis.com gstatic.com""".split()

NAME = re.compile(r"^(?=.{4,253}$)([a-z0-9_]([a-z0-9_-]{0,61}[a-z0-9_])?\.)+[a-z][a-z0-9-]{1,62}$")

def main(home):
    names = set(WHOLE)
    for source in TAKE:
        for line in (pathlib.Path(home) / "data" / source / "hosts").read_text(encoding="utf-8", errors="ignore").splitlines():
            parts = line.split("#")[0].split()
            if len(parts) >= 2 and parts[0] in ("0.0.0.0", "127.0.0.1"):
                for name in parts[1:]:
                    name = name.lower().rstrip(".")
                    if NAME.match(name): names.add(name)
    names -= set(KEEP)
    def covered(name):   # a bigger site it belongs to is on the list already
        p = name.split(".")
        return any(".".join(p[i:]) in names for i in range(1, len(p) - 1))
    left = sorted(n for n in names if not covered(n))
    out = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets/adblock.txt"
    out.write_text("\n".join(left) + "\n")
    print(len(left), "sites,", out.stat().st_size // 1024, "KB")

if __name__ == "__main__": main(sys.argv[1])
