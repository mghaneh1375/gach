// Run explicitly with mongosh against the intended application database after deploying v3.
// Idempotent: only generated presentation fields are removed; answers and scoring facts remain.
db.getCollection("psychology_attempt").updateMany(
    { status: "complete", result: { $type: "object" } },
    { $unset: {
        "result.interpretation": "",
        "result.notes": "",
        "result.report": "",
        "result.interpretationVersion": ""
    } }
);
