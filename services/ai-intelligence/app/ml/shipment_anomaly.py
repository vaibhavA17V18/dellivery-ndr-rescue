"""Shipment-level signals from actual NDR snapshots, not population stereotypes.
No phone, name, full address or external model calls. No mutation authority.
"""
from collections import defaultdict, Counter
from datetime import datetime
import math

def number(value):
    if isinstance(value,bool):return None
    try:
        x=float(value)
        return x if math.isfinite(x) and x>=0 else None
    except (TypeError,ValueError):return None

def items_features(items):
    if not isinstance(items,list):return None,None,()
    counts=Counter()
    known=True
    for item in items:
        if not isinstance(item,dict):
            known=False;continue
        key=next((str(item[k]).strip().casefold() for k in ("sku","sku_id","product_id","item_id","name","product_name") if item.get(k)),None)
        qty=number(item.get("quantity",item.get("qty")))
        if not key or qty is None or not qty.is_integer() or qty>10000:
            known=False;continue
        counts[key]+=int(qty)
    if not known or not counts:return None,None,()
    return sum(counts.values()),max(counts.values()),tuple(sorted(counts.items()))

def timestamp(value):
    try:return datetime.fromisoformat(str(value).replace("Z","+00:00")).timestamp()
    except (ValueError,TypeError,OverflowError):return None

def scan_shipments(rows):
    # Bound resource use. Deduplicate on AWB (one record per shipment).
    unique={(str(r.get("brand","")),str(r["awb"])):r for r in rows[:2500] if r.get("awb")}
    by_brand=defaultdict(list);by_customer=defaultdict(list)
    entries=[]
    for (_,awb),r in unique.items():
        qty,max_qty,signature=items_features(r.get("items"))
        e={"awb":awb,"brand":str(r.get("brand","")),"customer":str(r.get("customer_id","")),
           "cod":number(r.get("cod_amount")),"attempt":number(r.get("attempt_no")),
           "qty":qty,"max_qty":max_qty,"signature":signature,"at":timestamp(r.get("attempted_at")),
           "region":str(r.get("pincode",""))[:3]}
        entries.append(e);by_brand[e["brand"]].append(e)
        if e["customer"]:by_customer[(e["brand"],e["customer"])].append(e)
    alerts=[];available=sum(e["qty"] is not None for e in entries)
    for brand,group in by_brand.items():
        # Fit within brand, use only features that actually exist for each sample.
        model_scores={}
        # Model the available dimensions; missing quantity is not imputed as zero.
        base=[e for e in group if e["cod"] is not None and e["attempt"] is not None]
        full=[e for e in base if e["qty"] is not None]
        for usable,include_quantity in ((base,False),(full,True)):
            if len(usable)<30:continue
            from sklearn.ensemble import IsolationForest
            matrix=[[math.log1p(e["cod"]),e["attempt"]]+([math.log1p(e["qty"]),math.log1p(e["max_qty"])] if include_quantity else []) for e in usable]
            model=IsolationForest(n_estimators=48,random_state=42,contamination="auto",n_jobs=1).fit(matrix)
            model_scores.update({e["awb"]:float(score) for e,score in zip(usable,model.decision_function(matrix))})
        amounts=sorted(e["cod"] for e in group if e["cod"] is not None and e["cod"]>0)
        median=amounts[len(amounts)//2] if amounts else 0
        p95=amounts[min(len(amounts)-1,int(.95*len(amounts)))] if amounts else 0
        for e in group:
            reasons=[];details={}
            if e["max_qty"] is not None and e["max_qty"]>=5:
                reasons.append("HIGH_IDENTICAL_QUANTITY");details["identical_quantity"]=e["max_qty"]
            history=by_customer.get((brand,e["customer"]),[]) if e["customer"] else []
            if e["signature"] and e["at"] is not None:
                duplicates=[h for h in history if h["awb"]!=e["awb"] and h["signature"]==e["signature"] and h["at"] is not None and abs(h["at"]-e["at"])<=172800]
                if duplicates:
                    reasons.append("SIMILAR_RECENT_SHIPMENTS");details["similar_shipments"]=len(duplicates)+1
            if len(amounts)>=20 and e["cod"] is not None and e["cod"]>max(p95,3*median,median+1000):
                reasons.append("HIGH_COD_RELATIVE_TO_BRAND")
            if e["attempt"] is not None and e["attempt"]>=4:reasons.append("REPEATED_FAILED_ATTEMPTS")
            prior=[h for h in history if h["at"] is not None and e["at"] is not None and h["at"]<e["at"]]
            prior_qty=sorted(h["qty"] for h in prior if h["qty"] is not None)
            if len(prior_qty)>=5 and e["qty"] is not None and e["qty"]>=max(5,3*prior_qty[len(prior_qty)//2]):
                reasons.append("UNUSUAL_CUSTOMER_QUANTITY")
            # Geography is evidence only with sufficient history and another independent signal.
            regions=Counter(h["region"] for h in prior if len(h["region"])==3 and h["region"].isdigit())
            if reasons and sum(regions.values())>=5 and len(e["region"])==3 and e["region"].isdigit() and e["region"] not in regions:
                reasons.append("NEW_REGION_IN_OBSERVED_NDR_HISTORY")
            score=model_scores.get(e["awb"])
            if score is not None and score<-.1:reasons.append("ML_OUTLIER")
            if reasons:
                alerts.append({"awb":e["awb"],"brand":brand,"reasons":reasons,"details":details,"score":round(score,4) if score is not None else None})
    return {"alerts":alerts,"coverage":{"shipments":len(entries),"quantity_available":available},
            "notice":"NDR snapshots only; similarity uses failure timestamps, not verified order placement times. Signals request verification, never cancellation."}
