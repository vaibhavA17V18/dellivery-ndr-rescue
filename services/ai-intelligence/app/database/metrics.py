from .connection import db
def record(intent,elapsed_ms,policy_unavailable):
    # Aggregate technical metadata only, never chat bodies, phone numbers or addresses.
    with db() as con:
        con.execute("CREATE TABLE IF NOT EXISTS ai.interpretation_metrics (day DATE NOT NULL,intent TEXT NOT NULL,calls BIGINT NOT NULL DEFAULT 0,total_ms BIGINT NOT NULL DEFAULT 0,policy_errors BIGINT NOT NULL DEFAULT 0,PRIMARY KEY(day,intent))")
        con.execute("""INSERT INTO ai.interpretation_metrics(day,intent,calls,total_ms,policy_errors)
          VALUES(current_date,%s,1,%s,%s) ON CONFLICT(day,intent) DO UPDATE SET
          calls=ai.interpretation_metrics.calls+1,total_ms=ai.interpretation_metrics.total_ms+excluded.total_ms,
          policy_errors=ai.interpretation_metrics.policy_errors+excluded.policy_errors""",(intent,elapsed_ms,int(policy_unavailable)))
