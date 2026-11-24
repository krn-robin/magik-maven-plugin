# compare.py <dirA> <dirB> <module>...: compares <module>.jar files of two build outputs.
# Reports raw sha256 equality and equality after masking the class counter (__<digits>).
import hashlib, re, sys, zipfile
a, b, mods = sys.argv[1], sys.argv[2], sys.argv[3:]
def entries(path):
    with zipfile.ZipFile(path) as z:
        out = {}
        for n in z.namelist():
            out[re.sub(rb"__\d+", b"__N", n.encode())] = re.sub(rb"__\d+", b"__N", z.read(n))
        return out
for m in mods:
    pa, pb = f"{a}/{m}.jar", f"{b}/{m}.jar"
    raw = hashlib.sha256(open(pa, "rb").read()).digest() == hashlib.sha256(open(pb, "rb").read()).digest()
    ea, eb = entries(pa), entries(pb)
    print(f"{m}: raw_identical={raw} masked_identical={ea == eb} entries={len(ea)}/{len(eb)}")
