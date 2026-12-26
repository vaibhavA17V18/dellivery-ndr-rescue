import subprocess,sys
# Reuse the health, authorization and migration checks without revealing logs or PII.
if __name__=="__main__":subprocess.run([sys.executable,"scripts/smoke.py"],check=True)
