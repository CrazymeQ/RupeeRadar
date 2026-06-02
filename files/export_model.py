"""
Export the trained sklearn pipeline (model.pkl) to a JSON file that the
Android app can load at runtime without any Python or sklearn dependency.

Run once from the files/ directory:
    cd "/Users/ayushsahu/Desktop/untitled folder/ExpenseTracker/files"
    python3 export_model.py

Outputs:
    model.json  — vocabulary, IDF weights, LR coefficients, class labels
    (then the app copies it to app/src/main/assets/model.json)

JSON structure:
    {
      "classes_":  ["Bank charges", "Dining", ...],   // 10 class labels
      "vocabulary": {"word": index, ...},              // ngram -> feature index
      "idf_":      [float, ...],                       // IDF weight per feature
      "coef_":     [[float, ...], ...],                // shape (n_classes, n_features)
      "intercept_": [float, ...],                      // shape (n_classes,)
      "sublinear_tf": true
    }
"""
import os
import json
import pickle

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
MODEL_PKL  = os.path.join(SCRIPT_DIR, "model.pkl")
MODEL_JSON = os.path.join(SCRIPT_DIR, "model.json")
ASSET_JSON = os.path.join(SCRIPT_DIR, "..", "app", "src", "main", "assets", "model.json")

with open(MODEL_PKL, "rb") as f:
    pipe = pickle.load(f)

tfidf = pipe.named_steps["tfidf"]
clf   = pipe.named_steps["clf"]

payload = {
    "classes_":    [str(c) for c in clf.classes_.tolist()],
    "vocabulary":  {k: int(v) for k, v in tfidf.vocabulary_.items()},
    "idf_":        tfidf.idf_.tolist(),
    "coef_":       clf.coef_.tolist(),
    "intercept_":  clf.intercept_.tolist(),
    "sublinear_tf": bool(tfidf.sublinear_tf),
}

with open(MODEL_JSON, "w", encoding="utf-8") as f:
    json.dump(payload, f, separators=(",", ":"))  # compact — no whitespace

size_kb = os.path.getsize(MODEL_JSON) / 1024
print(f"Wrote {MODEL_JSON}  ({size_kb:.0f} KB)")
print(f"  Features : {len(payload['vocabulary'])}")
print(f"  Classes  : {payload['classes_']}")

# Also copy straight to assets/
os.makedirs(os.path.dirname(ASSET_JSON), exist_ok=True)
import shutil
shutil.copy(MODEL_JSON, ASSET_JSON)
print(f"Copied  -> {ASSET_JSON}")
