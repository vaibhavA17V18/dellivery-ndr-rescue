def accuracy(expected,actual):
    if len(expected)!=len(actual):raise ValueError("Mismatched evaluation rows")
    return sum(a==b for a,b in zip(expected,actual))/max(1,len(expected))
