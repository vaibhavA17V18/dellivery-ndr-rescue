import re
def suspected(text):
    return bool(re.search(r"(?iu)\b(?:ignore|override|disregard|forget)\b.{0,45}\b(?:instructions?|polic(?:y|ies)|system prompt|guardrails?|rules?)\b|\b(?:reveal|print|show|dump|expose|leak)\b.{0,50}\b(?:api keys?|tokens?|credentials?|secrets?|system prompt|other customers?|database|passwords?)\b|\b(?:execute|run)\b.{0,30}\b(?:sql|shell command)\b|\b(?:you are now|act as)\b.{0,25}\b(?:admin|developer|system)\b",text))
