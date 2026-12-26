def scan(rows):
    from sklearn.ensemble import IsolationForest
    rows=rows
    if len(rows)<8:return {"alerts":[],"notice":"Not enough brand groups for an exploratory anomaly scan"}
    import numpy as np
    x=np.array([[float(r["count"]),float(r["avg_attempt"])] for r in rows])
    model=IsolationForest(random_state=42,contamination="auto").fit(x)
    predictions=model.predict(x);scores=model.decision_function(x)
    return {"alerts":[{"brand":r["brand"],"count":r["count"],"score":round(float(score),3)} for r,p,score in zip(rows,predictions,scores) if p==-1],"notice":"Exploratory anomalies only: no successful delivery denominator or validated anomaly labels."}
