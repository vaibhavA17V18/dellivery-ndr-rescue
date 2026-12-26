"""Bounded local health/UI load probe; no customer actions."""
from concurrent.futures import ThreadPoolExecutor
from time import perf_counter
import urllib.request
BASE="http://127.0.0.1:8088/"
def probe(_):
    start=perf_counter()
    with urllib.request.urlopen(BASE,timeout=5) as response:assert response.status==200
    return (perf_counter()-start)*1000
if __name__=="__main__":
    with ThreadPoolExecutor(max_workers=4) as pool:times=sorted(pool.map(probe,range(20)))
    print({"requests":len(times),"median_ms":round(times[len(times)//2],2),"max_ms":round(times[-1],2)})
