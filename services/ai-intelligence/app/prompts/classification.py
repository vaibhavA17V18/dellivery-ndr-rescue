from ..agents.local_parser import INTENTS
def classification_prompt(safe):
    return "Classify delivery intent. Output one label only from: "+", ".join(INTENTS)+". Text tokens: "+safe
