"""Local-only exploratory analysis. Run from repository root."""
from pathlib import Path
import json
from collections import Counter
import pandas as pd
import numpy as np
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
import seaborn as sns

ROOT = Path.cwd()
OUT = ROOT / 'analytics/reports/private/eda'
OUT.mkdir(parents=True, exist_ok=True)
sns.set_theme(style='whitegrid', palette='viridis')
report = []
MIN_GROUP = 5

def say(s):
    report.append(str(s))
    print(s)

def load(name):
    paths = list((ROOT/'data/raw').rglob(name))
    if len(paths) != 1:
        raise RuntimeError(f'Expected one {name}; found {len(paths)}')
    rows, invalid = [], 0
    with paths[0].open(encoding='utf-8-sig') as f:
        for line in f:
            if not line.strip(): continue
            try:
                row = json.loads(line)
                if isinstance(row, dict): rows.append(row)
                else: invalid += 1
            except json.JSONDecodeError: invalid += 1
    say(f'{name}: {len(rows)} valid objects; {invalid} invalid/non-object lines')
    return rows, pd.json_normalize(rows, sep='.')

def findcol(df, aliases):
    for alias in aliases:
        for c in df.columns:
            if c.lower().split('.')[-1] == alias: return c
    return None

def save(fig, name):
    fig.tight_layout(); fig.savefig(OUT/f'{name}.png', dpi=160); plt.close(fig)

def profile(rows, df, name):
    say(f'\n{name}: {df.shape[0]} rows, {df.shape[1]} flattened columns')
    say(f'Exact duplicate records: {len(rows)-len(set(json.dumps(r,sort_keys=True) for r in rows))}')
    # Column names and counts only; never print example values.
    for c in df.columns:
        say(f'  {c}: {df[c].dtype}; missing={df[c].isna().sum()}')
    if len(df.columns):
        missing = df.isna().mean().mul(100).sort_values(ascending=False).head(25)
        fig, ax = plt.subplots(figsize=(10, max(3,len(missing)*.32)))
        missing.sort_values().plot.barh(ax=ax,color='#15966b'); ax.set(xlabel='Missing (%)',title=f'{name}: missing values'); save(fig,name+'_missing')

def category(df, aliases, name, pareto=False):
    c = findcol(df,aliases)
    if c is None:
        say(f'{name}: skipped (field not found)'); return None
    # Only explicitly selected business categories; suppress small groups.
    s = df[c].map(lambda x: str(x) if isinstance(x,(str,int,float,bool)) and not pd.isna(x) else 'Missing')
    counts = s.value_counts()
    if len(counts)>50 or any(len(str(x))>60 for x in counts.index):
        say(f'{name}: skipped (unexpected category cardinality/length)'); return None
    small = counts[counts<MIN_GROUP].sum(); counts=counts[counts>=MIN_GROUP]
    if small: counts.loc['Other (suppressed groups)']=small
    if counts.empty: return None
    # Labels remain local; review before sharing even aggregate output.
    say(f'\n{name} ({c}):\n{counts.to_string()}')
    fig,ax=plt.subplots(figsize=(10,max(3,len(counts)*.4)))
    counts.sort_values().plot.barh(ax=ax,color='#15966b'); ax.set(xlabel='Records',title=name); save(fig,name)
    if pareto:
        counts=counts.sort_values(ascending=False)
        fig,ax=plt.subplots(figsize=(11,5)); ax.bar(range(len(counts)),counts,color='#15966b'); ax.set_xticks(range(len(counts)),counts.index,rotation=35,ha='right'); ax.set_ylabel('Count'); ax2=ax.twinx(); ax2.plot(range(len(counts)),counts.cumsum()/counts.sum()*100,color='#dc7624',marker='o'); ax2.axhline(80,ls='--',color='gray'); ax2.set_ylabel('Cumulative %'); ax.set_title('NDR reason Pareto'); save(fig,'ndr_pareto')
    return c

ndr_rows, ndr = load('ndr_events.jsonl')
conv_rows, conv = load('sample_conversations.jsonl')
profile(ndr_rows,ndr,'ndr'); profile(conv_rows,conv,'conversations')
reason=category(ndr,['reason_code','ndr_reason','failure_reason','reason'],'ndr_reasons',True)
lang=category(ndr,['language','customer_language','preferred_language','lang'],'ndr_languages')
category(ndr,['payment_mode','payment_method'],'payment_modes')
category(conv,['language','customer_language','lang'],'conversation_languages')
outcome=category(conv,['expected_outcome','gold_outcome','outcome','expected_action','gold_action','action','type'],'expected_outcomes')
category(conv,['reason_code','ndr_reason','failure_reason'],'conversation_reasons')
# Conversation length, without displaying messages.
turns=findcol(conv,['customer_turns','turns','messages'])
if turns:
    lengths=conv[turns].map(lambda x: len(x) if isinstance(x,list) else np.nan).dropna()
    if len(lengths):
        say(f'\nConversation turn count: n={len(lengths)}, median={lengths.median():.1f}, mean={lengths.mean():.2f}, max={lengths.max()}, empty={(lengths==0).sum()}')
        fig,ax=plt.subplots(); ax.hist(lengths,bins=np.arange(-.5,lengths.max()+1.5),color='#15966b'); ax.set(xlabel='Turns',ylabel='Conversations',title='Conversation length'); save(fig,'conversation_length')
else: say('Conversation length: skipped (field not found)')
# Temporal coverage; no exact customer-level timestamps printed.
time=findcol(ndr,['attempted_at','attempt_at','attempt_time','attempt_timestamp','created_at','event_time','timestamp','ndr_at','attempt_date'])
if time:
    dates=pd.to_datetime(ndr[time],errors='coerce',utc=True,format='mixed').dt.tz_convert('Asia/Kolkata')
    say(f'\nTimestamp field {time}: {dates.notna().sum()} parseable records')
    daily=dates.dropna().dt.date.value_counts().sort_index()
    if len(daily):
        fig,ax=plt.subplots(figsize=(10,4)); daily.plot(ax=ax,marker='o',color='#15966b'); ax.set(ylabel='NDR records',title='Daily NDR event counts (IST)'); save(fig,'daily_ndr')
        say(f'Days observed: {len(daily)}; median daily count: {daily.median():.1f}; maximum: {daily.max()}')
        say('Counts are not failure rates: successful delivery denominator is required.')
else: say('Temporal analysis: skipped (timestamp field not found)')
# Cross-tab of known business categories, suppress sparse cells.
if reason and lang:
    a=ndr[reason].astype(str); b=ndr[lang].astype(str)
    if a.nunique()<=30 and b.nunique()<=20:
        tab=pd.crosstab(a,b); masked=tab.where(tab>=MIN_GROUP)
        fig,ax=plt.subplots(figsize=(10,6)); sns.heatmap(masked,annot=True,fmt='.0f',cmap='YlGn',ax=ax); ax.set_title('NDR reason by language (small cells hidden)'); save(fig,'reason_language')
# Brand distribution without revealing brand names.
brand=findcol(ndr,['brand_id','brand','merchant_id','merchant'])
if brand:
    s=ndr[brand].map(lambda x: str(x) if isinstance(x,(str,int)) else None).dropna().value_counts()
    if len(s):
        say(f'\nBrand groups: {len(s)}; median NDR count/group: {s.median():.1f}; largest group share: {s.max()/s.sum():.1%}')
        fig,ax=plt.subplots(); ax.hist(s,bins=min(20,max(1,len(s))),color='#15966b'); ax.set(xlabel='NDR count per brand',ylabel='Number of brands',title='Brand volume distribution'); save(fig,'brand_volume')
# Only numeric, non-identifier operational features; do not fit a model blindly.
allowed={'attempt_count','attempt_number','attempt_no','order_value','cod_amount','amount','distance','delivery_attempts','weight','shipment_age','delay_minutes'}
features=[c for c in ndr.select_dtypes(include='number').columns if c.lower().split('.')[-1] in allowed]
say(f'\nCandidate numeric ML features: {features}')
for c in features:
    s=ndr[c].dropna(); q1,q3=s.quantile([.25,.75]); iqr=q3-q1
    if len(s):
        flagged=int(((s<q1-1.5*iqr)|(s>q3+1.5*iqr)).sum()) if iqr>0 else 0
        say(f'{c}: n={len(s)}, median={s.median():.2f}, IQR={iqr:.2f}, IQR flags={flagged}'+(' (zero IQR; rule skipped)' if iqr==0 else ''))
        fig,ax=plt.subplots(); ax.boxplot(s,vert=False); ax.set_title(c+' distribution'); save(fig,'numeric_'+c.replace('.','_'))
if len(features)>=2:
    fig,ax=plt.subplots(); sns.heatmap(ndr[features].corr(method='spearman'),annot=True,cmap='vlag',vmin=-1,vmax=1,ax=ax); ax.set_title('Spearman feature correlations'); save(fig,'numeric_correlation')
say('\nML caution: NDR-only data cannot establish delivery failure probability or validate rescue prediction without suitable outcomes and denominators. IQR flags are not confirmed anomalies. Isolation Forest deferred until feature suitability is reviewed.')
say('Policy documents: review locally for allowed actions, language, consent, time windows, escalation and brand rules; do not treat conversation samples as authoritative policy.')
say('Privacy: all outputs are local/private. Review labels and aggregates before sharing; no raw records or message text should be shared.')
(OUT/'summary.txt').write_text('\n'.join(report)+'\n',encoding='utf-8')
print(f'\nReports saved to {OUT}')
