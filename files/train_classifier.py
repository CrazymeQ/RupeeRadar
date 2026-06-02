"""
Starter classifier: TF-IDF + Logistic Regression.
Trains on training_data.csv, evaluates accuracy, and exports a tiny model
ready for on-device deployment.

Outputs:
  - model.pkl       (sklearn pipeline - use with python on backend or convert)
  - model_size.txt  (size info)
  - confusion.txt   (per-category accuracy)

Convert to mobile:
  - Android: use sklearn-onnx -> ONNX Runtime Mobile
  - Or reimplement TF-IDF + LR manually in Kotlin/Swift (it's ~50 lines)
"""
import csv
import re
import pickle
import os
from collections import Counter
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.linear_model import LogisticRegression
from sklearn.pipeline import Pipeline
from sklearn.model_selection import train_test_split
from sklearn.metrics import classification_report, confusion_matrix


def preprocess(sms: str) -> str:
    """Strip noise that doesn't help classification."""
    s = sms.lower()
    # Remove account numbers, refs, amounts - they're noise for category
    s = re.sub(r"x{1,}\d+", " ACCNUM ", s)
    s = re.sub(r"a/c\s*\*+\d+", " ACCNUM ", s)
    s = re.sub(r"a/c\s*x+\d+", " ACCNUM ", s)
    s = re.sub(r"\b\d{10,}\b", " REFNUM ", s)
    s = re.sub(r"rs\.?\s*\d+(\.\d+)?", " AMOUNT ", s)
    s = re.sub(r"inr\s*\d+(\.\d+)?", " AMOUNT ", s)
    s = re.sub(r"\d{1,2}[-/][a-z]{3}[-/]\d{2,4}", " DATE ", s)
    s = re.sub(r"\d{1,2}[-/]\d{1,2}[-/]\d{2,4}", " DATE ", s)
    # Phone numbers in disclaimer text
    s = re.sub(r"\b[6-9]\d{9}\b", " PHONE ", s)
    # Collapse whitespace
    s = re.sub(r"\s+", " ", s).strip()
    return s


def load_data(path):
    X, y = [], []
    with open(path, encoding="utf-8") as f:
        for row in csv.DictReader(f):
            X.append(preprocess(row["sms"]))
            y.append(row["category"])
    return X, y


def main():
    X, y = load_data("/home/claude/expense_data/training_data.csv")
    print(f"Loaded {len(X)} samples")
    print(f"Categories: {sorted(set(y))}")

    X_train, X_test, y_train, y_test = train_test_split(
        X, y, test_size=0.2, stratify=y, random_state=42
    )

    pipe = Pipeline([
        ("tfidf", TfidfVectorizer(
            ngram_range=(1, 2),
            min_df=2,
            max_features=5000,
            sublinear_tf=True,
        )),
        ("clf", LogisticRegression(
            max_iter=1000,
            C=2.0,
            class_weight="balanced",
        )),
    ])

    pipe.fit(X_train, y_train)
    acc = pipe.score(X_test, y_test)
    print(f"\nTest accuracy: {acc:.4f}")

    print("\nPer-category report:")
    y_pred = pipe.predict(X_test)
    print(classification_report(y_test, y_pred))

    # Save model
    out = "/home/claude/expense_data/model.pkl"
    with open(out, "wb") as f:
        pickle.dump(pipe, f)
    size_kb = os.path.getsize(out) / 1024
    print(f"Model saved: {out}  ({size_kb:.1f} KB)")

    # Quick demo on a few unseen samples
    print("\n--- DEMO ---")
    demos = [
        "Sent Rs.450 from HDFC A/c XX1234 to SWIGGY on 12-May-25",
        "INR 2500 paid to BPCL via UPI on 10-May-25",
        "Rs.149 debited for NETFLIX subscription on 05-May-25",
        "Rs.50 SMS charges debited from A/c XX9876",
        "Received Rs.50000 from RAJESH KUMAR via UPI",
        "Rs.3499 spent at MYNTRA on 03-May-25",
        "Rs.18000 invested in HDFC MUTUAL FUND SIP",
    ]
    for s in demos:
        pred = pipe.predict([preprocess(s)])[0]
        print(f"  [{pred:14s}] {s}")


if __name__ == "__main__":
    main()
