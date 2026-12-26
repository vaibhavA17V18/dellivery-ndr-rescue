def chunks(text, size=800, overlap=100):
    text=text.strip()[:40000]
    if size<=overlap or overlap<0:raise ValueError("Invalid chunk settings")
    return list(dict.fromkeys(text[i:i+size] for i in range(0,len(text),size-overlap) if len(text[i:i+size].strip())>10))
