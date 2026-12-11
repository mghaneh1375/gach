package irysc.gachesefid.DB;

import static com.mongodb.client.model.Filters.eq;

import org.bson.Document;

public class PsychologyExamRepository extends NotCachedDocumentRepository {

    public PsychologyExamRepository() {
        super("psychology_exam");
    }

    public Document findByCode(String code) {
        return find(eq("code", code)).first();
    }
}
