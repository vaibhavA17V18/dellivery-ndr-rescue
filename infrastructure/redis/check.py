import subprocess
def main():
    out=subprocess.check_output(["docker","compose","exec","-T","redis","redis-cli","PING"],text=True).strip()
    if out!="PONG":raise RuntimeError("Redis unavailable")
    print("PASS | Redis")
if __name__=="__main__":main()
