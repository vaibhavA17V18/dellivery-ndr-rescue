"""Run consolidated release verification. Live mutation is strictly opt-in and MOCK only."""
import argparse, os, subprocess, sys
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
def run(*cmd,env=None):
    print('+',' '.join(cmd),flush=True)
    subprocess.run(cmd,cwd=ROOT,env=env,check=True)
def main():
    p=argparse.ArgumentParser();p.add_argument('--live-seeded',action='store_true',help='Intentionally changes selected mock shipments only');args=p.parse_args()
    for f in sorted((ROOT/'tests/unit').glob('test_*.py'))+sorted((ROOT/'tests/safety').glob('test_*.py'))+sorted((ROOT/'services/ai-intelligence/tests').glob('test_*.py')):
        run(sys.executable,str(f.relative_to(ROOT)))
    for service in ('tms-integration','ndr-operations'):
        run('mvn','-B','-f',f'services/{service}/pom.xml','clean','test')
    run('docker','compose','config','--quiet')
    env=dict(os.environ)
    if args.live_seeded:env['EVAL_ENABLED']='true'
    run('docker','compose','up','-d','--build','--wait',env=env)
    run('docker','compose','restart','kong',env=env)
    run(sys.executable,'scripts/smoke.py')
    run(sys.executable,'scripts/verify_handoffs.py')
    if args.live_seeded:
        try:run(sys.executable,'tests/integration/test_recovery_paths.py','--use-seeded-cases')
        finally:
            # Evaluation API must not remain exposed merely because testing was run.
            if os.environ.get('EVAL_ENABLED','false').lower()!='true':
                run('docker','compose','up','-d','--no-deps','ndr-operations',env={**os.environ,'EVAL_ENABLED':'false'})
                run('docker','compose','restart','kong')
    else:print('Live seeded recovery test not run; use --live-seeded on your mock sandbox only.',flush=True)
if __name__=='__main__':main()
