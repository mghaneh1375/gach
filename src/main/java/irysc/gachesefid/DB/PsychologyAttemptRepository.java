package irysc.gachesefid.DB;

import static com.mongodb.client.model.Filters.*;

import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import org.bson.Document;
import org.bson.types.ObjectId;

public class PsychologyAttemptRepository extends NotCachedDocumentRepository {

    private final Runnable enrollmentChanged;

    public PsychologyAttemptRepository(Runnable enrollmentChanged) {
        super("psychology_attempt");
        createIndex(Indexes.ascending("exam_code", "user_id"), new IndexOptions().unique(true));
        this.enrollmentChanged = enrollmentChanged;
    }

    public Document activate(ObjectId id, Object order, ObjectId transactionId) {
        Document previous = findOneAndUpdate(
            and(
                    eq("_id", id),
                    eq("order_id", order),
                    eq("status", "pending")
            ),
            new Document(
                "$set",
                new Document("status", "active")
                    .append("payment_status", "success")
                    .append("transaction_id", transactionId)
            )
        );
        if (previous != null) enrollmentChanged.run();
        return previous;
    }
}
