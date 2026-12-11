package irysc.gachesefid.DB;

import com.mongodb.client.model.UpdateOptions;
import irysc.gachesefid.Main.GachesefidApplication;
import org.bson.Document;

import static com.mongodb.client.model.Filters.eq;

public class TeacherBioRepository extends Common {

    public TeacherBioRepository() {
        init();
    }

    @Override
    void init() {
        table = "teacher_bio";
        secKey = "name";
        documentMongoCollection = GachesefidApplication.mongoDatabase.getCollection(table);
    }

    public void syncFromContent(Document content) {
        String teacherNames = content.getString("teacher");
        if (teacherNames == null)
            return;
        String[] teachers = teacherNames.split("__");
        String teacherNids = content.getString("nids");
        String[] nids = teacherNids == null ? new String[0] : teacherNids.split("__");

        for (int i = 0; i < teachers.length; i++) {
            String name = teachers[i];
            if (name.isBlank())
                continue;

            Document teacher = new Document("name", name);
            if (i == 0 && content.get("teacher_bio") != null)
                teacher.put("bio", content.getString("teacher_bio"));
            if (i < nids.length && !nids[i].isBlank() && !nids[i].equals("*"))
                teacher.put("nid", nids[i]);

            updateOne(eq("name", name), new Document("$setOnInsert", teacher), new UpdateOptions().upsert(true));
        }
    }
}
