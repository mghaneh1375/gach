package irysc.gachesefid.DB;

import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;

public class PsychologyMediaRepository extends NotCachedDocumentRepository {

    public PsychologyMediaRepository() {
        super("psychology_media");
        createIndex(Indexes.ascending("exam_code", "kind"), new IndexOptions().unique(true));
    }
}
