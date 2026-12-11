package irysc.gachesefid.DB;

import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;

public class PsychologySettingsRepository extends NotCachedDocumentRepository {

    public PsychologySettingsRepository() {
        super("psychology_settings");
        createIndex(Indexes.ascending("exam_code"), new IndexOptions().unique(true));
    }
}
