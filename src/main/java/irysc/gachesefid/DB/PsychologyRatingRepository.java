package irysc.gachesefid.DB;

import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;

public class PsychologyRatingRepository extends NotCachedDocumentRepository {

    public PsychologyRatingRepository() {
        super("psychology_rating");
        createIndex(Indexes.ascending("exam_code", "user_id"), new IndexOptions().unique(true));
    }
}
