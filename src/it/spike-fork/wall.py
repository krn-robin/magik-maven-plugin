# wall.py <log> <cwd> <shell-command>: runs the command, prints "<seconds> <rc>".
import subprocess, sys, time
log, cwd, cmd = sys.argv[1], sys.argv[2], sys.argv[3]
with open(log, "ab") as f:
    t0 = time.perf_counter()
    rc = subprocess.call(["sh", "-c", cmd], cwd=cwd, stdout=f, stderr=subprocess.STDOUT)
    dt = time.perf_counter() - t0
print(f"{dt:.3f} {rc}")
