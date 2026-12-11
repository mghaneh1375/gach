package irysc.gachesefid.DB;


import com.fasterxml.jackson.core.JsonProcessingException;
import com.mongodb.BasicDBObject;
import com.mongodb.client.*;
import com.mongodb.client.model.UnwindOptions;
import com.mongodb.client.model.UpdateOptions;
import com.mongodb.client.model.Variable;
import com.mongodb.client.model.WriteModel;
import irysc.gachesefid.Dto.Report.BuyReport.BuyerInfoDto;
import irysc.gachesefid.Utility.Utility;
import lombok.Getter;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.json.JSONArray;

import java.util.*;
import java.util.stream.Collectors;

import static com.mongodb.client.model.Aggregates.*;
import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Projections.*;
import static irysc.gachesefid.Main.GachesefidApplication.objectMapper;
import static irysc.gachesefid.Utility.StaticValues.*;

public abstract class Common extends Repository {

    MongoCollection<Document> documentMongoCollection = null;

    @Getter
    String table = "";
    String secKey = "";

    public boolean exist(Bson filter) {
        return documentMongoCollection.countDocuments(filter) > 0;
    }

    public ArrayList<Document> find(Bson filter, Bson project) {

        FindIterable<Document> cursor;

        if (project == null) {
            if (filter == null)
                cursor = documentMongoCollection.find();
            else
                cursor = documentMongoCollection.find(filter);
        } else {
            if (filter == null)
                cursor = documentMongoCollection.find().projection(project);
            else
                cursor = documentMongoCollection.find(filter).projection(project);
        }

        ArrayList<Document> result = new ArrayList<>();

        for (Document doc : cursor)
            result.add(doc);

        return result;
    }

    public ArrayList<ObjectId> findJustIds(Bson filter) {

        FindIterable<Document> cursor;

        if (filter == null)
            cursor = documentMongoCollection.find().projection(JUST_ID);
        else
            cursor = documentMongoCollection.find(filter).projection(JUST_ID);

        ArrayList<ObjectId> result = new ArrayList<>();

        for (Document doc : cursor)
            result.add(doc.getObjectId("_id"));

        return result;
    }

    public int count(Bson filter) {
        if (filter == null)
            return (int) documentMongoCollection.countDocuments();

        return (int) documentMongoCollection.countDocuments(filter);
    }

    synchronized
    public ArrayList<Document> find(Bson filter, Bson project, Bson orderBy) {
        FindIterable<Document> cursor;

        if (project == null) {
            if (filter == null)
                cursor = documentMongoCollection.find();
            else
                cursor = documentMongoCollection.find(filter);
        } else {
            if (filter == null)
                cursor = documentMongoCollection.find().projection(project);
            else
                cursor = documentMongoCollection.find(filter).projection(project);
        }
        cursor.sort(orderBy);

        ArrayList<Document> result = new ArrayList<>();
        for (Document doc : cursor)
            result.add(doc);

        return result;
    }

    synchronized
    public ArrayList<Document> findLimited(Bson filter, Bson project, Bson orderBy, int skip, int limit) {
        FindIterable<Document>
                cursor = documentMongoCollection.find(filter).sort(orderBy).projection(project).skip(skip).limit(limit);

        ArrayList<Document> result = new ArrayList<>();
        for (Document doc : cursor)
            result.add(doc);

        return result;
    }

    public Document findOne(Bson filter, Bson project) {

        FindIterable<Document> cursor;
        if (project == null)
            cursor = documentMongoCollection.find(filter);
        else
            cursor = documentMongoCollection.find(filter).projection(project);

        if (cursor.iterator().hasNext())
            return cursor.iterator().next();

        return null;
    }

    public Document findOne(Bson filter, Bson project, Bson orderBy) {

        FindIterable<Document> cursor;
        if (project == null)
            cursor = documentMongoCollection.find(filter).sort(orderBy);
        else
            cursor = documentMongoCollection.find(filter).projection(project).sort(orderBy);

        if (cursor.iterator().hasNext())
            return cursor.iterator().next();

        return null;
    }

    public Document findOneAndDelete(Bson filter) {
        Document deleted = documentMongoCollection.findOneAndDelete(filter);

        if (deleted != null) {
            removeFromCache(table, deleted.getObjectId("_id"));
            if (secKey != null)
                removeFromCache(table, deleted.get(secKey));
        }

        return deleted;
    }

    public Document findOneAndUpdate(Bson filter, Bson update) {
        return documentMongoCollection.findOneAndUpdate(filter, update);
    }

    public Document findOneAndUpdate(ObjectId id, Bson update) {
        return documentMongoCollection.findOneAndUpdate(eq("_id", id), update);
    }

    public synchronized Document findById(ObjectId id) {

        Document cached = isInCache(table, id);
        if (cached != null)
            return cached;

        FindIterable<Document> cursor = documentMongoCollection.find(eq("_id", id));
        if (cursor.iterator().hasNext()) {
            Document doc = cursor.iterator().next();

            if (!table.isEmpty()) {
                if (secKey == null || secKey.isEmpty())
                    addToCache(table, doc, null, CLASS_LIMIT_CACHE_SIZE, CLASS_EXPIRATION_SEC);
                else
                    addToCache(table, doc, doc.get(secKey), CLASS_LIMIT_CACHE_SIZE, CLASS_EXPIRATION_SEC);
            }

            return doc;
        }

        return null;
    }

    public synchronized void clearBatchFromCache(List<Object> ids) {
        removeBatchFromCache(table, ids);
    }

    public synchronized void clearFromCache(Object o) {
        removeFromCache(table, o);
    }

    public synchronized Document findBySecKey(Object val) {

        Document cached = isInCache(table, val);
        if (cached != null)
            return cached;

        FindIterable<Document> cursor = documentMongoCollection.find(eq(secKey, val));

        if (cursor.iterator().hasNext()) {
            Document doc = cursor.iterator().next();

            if (!table.isEmpty())
                addToCache(table, doc, val, CLASS_LIMIT_CACHE_SIZE, CLASS_EXPIRATION_SEC);

            return doc;
        }

        return null;
    }

    synchronized
    public String insertOneWithReturn(Document document) {
        documentMongoCollection.insertOne(document);
        return Utility.generateSuccessMsg(
                "id", document.getObjectId("_id").toString()
        );
    }

    synchronized
    public ObjectId insertOneWithReturnId(Document document) {
        documentMongoCollection.insertOne(document);
        return document.getObjectId("_id");
    }

    synchronized
    public void insertOne(Document newDoc) {
        documentMongoCollection.insertOne(newDoc);
    }

    synchronized

    public boolean registerStudentIfAbsent(ObjectId quizId, Document student) {
        boolean added =
            documentMongoCollection
                .updateOne(
                    and(eq("_id", quizId), ne("students._id", student.getObjectId("_id"))),
                    new Document("$push", new Document("students", student)).append(
                        "$inc",
                        new Document("registered", 1)
                    )
                )
                .getModifiedCount() == 1;
        clearFromCache(quizId);
        return added;
    }

    public void updateOne(ObjectId objectId, Bson update) {
        documentMongoCollection.updateOne(eq("_id", objectId), update);
    }

    synchronized
    public void updateOneWithClearCache(ObjectId objectId, Bson update) {
        documentMongoCollection.updateOne(eq("_id", objectId), update);
        clearFromCache(objectId);
    }

    synchronized
    public void updateOne(Bson filter, Bson update) {
        documentMongoCollection.updateOne(filter, update);
    }

    synchronized
    public void updateOne(Bson filter, Bson update, UpdateOptions options) {
        documentMongoCollection.updateOne(filter, update, options);
    }

    public void updateMany(Bson filter, Bson update) {
        documentMongoCollection.updateMany(filter, update);
    }

    public void updateManyByIds(List<ObjectId> ids, Bson update) {
        documentMongoCollection.updateMany(in("_id", ids), update);
        removeBatchFromCacheByIds(table, ids);
    }

    synchronized
    public void replaceOne(Bson filter, Document newDoc) {
        documentMongoCollection.replaceOne(filter, newDoc);
        removeFromCache(table, newDoc.getObjectId("_id"));

        if (secKey != null)
            removeFromCache(table, secKey);
    }

    synchronized
    public void replaceOne(ObjectId id, Document newDoc) {
        documentMongoCollection.replaceOne(eq("_id", id), newDoc);
        removeFromCache(table, id);

        if (secKey != null)
            removeFromCache(table, secKey);
    }

    public void replaceOneWithoutClearCache(ObjectId id, Document newDoc) {
        documentMongoCollection.replaceOne(eq("_id", id), newDoc);
    }

    abstract void init();

    synchronized
    public void deleteOne(Bson filter) {
        Document deleted = documentMongoCollection.findOneAndDelete(filter);

        if (deleted != null) {
            removeFromCache(table, deleted.getObjectId("_id"));
            if (secKey != null)
                removeFromCache(table, deleted.get(secKey));
        }
    }

    synchronized
    public void deleteOne(ObjectId id) {
        Document deleted = documentMongoCollection.findOneAndDelete(
                eq("_id", id)
        );

        if (deleted != null) {
            removeFromCache(table, deleted.getObjectId("_id"));
            if (secKey != null)
                removeFromCache(table, deleted.get(secKey));
        }
    }

    synchronized
    public void deleteOneWithCleanRemove(ObjectId id) {
        Document deleted = documentMongoCollection.findOneAndDelete(
                eq("_id", id)
        );

        if (deleted != null) {
            removeFromCache(table, deleted.getObjectId("_id"));
            if (secKey != null)
                removeFromCache(table, deleted.get(secKey));
            cleanRemove(deleted);
        }
    }

    public void deleteMany(Bson filter) {
        FindIterable<Document> cursor = documentMongoCollection.
                find(filter)
                .projection(JUST_ID);

        for (Document doc : cursor) {
            removeFromCache(table, doc.getObjectId("_id"));
            if (secKey != null)
                removeFromCache(table, doc.get(secKey));
        }

        documentMongoCollection.deleteMany(filter);
    }

    public AggregateIterable<Document> findWithJoinUser(
            String userKey, String finalUserKey,
            Bson match, Bson project,
            Bson sortFilter, Integer skip, Integer limit,
            Bson userProject
    ) {

        List<Bson> filters = new ArrayList<>();

        if (match != null)
            filters.add(match);

        if (userKey != null) {
            filters.add(lookup("user",
                    Collections.singletonList(new Variable<>("myId", "$" + userKey)), Arrays.asList(
                            match(expr(new Document("$eq", Arrays.asList("$_id", "$$myId")))),
                            userProject
                    ), finalUserKey));

            filters.add(unwind("$" + finalUserKey, new UnwindOptions().preserveNullAndEmptyArrays(true)));
        }

        if (project != null)
            filters.add(project);

        if (sortFilter != null)
            filters.add(sort(sortFilter));

        if (skip != null)
            filters.add(skip(skip));

        if (limit != null)
            filters.add(limit(limit));

        return documentMongoCollection.aggregate(filters);
    }


    // read only
    public ArrayList<Document> findByIds(List<ObjectId> objectIds, boolean preserveOrder) {

        ArrayList<Document> infos = new ArrayList<>();
        ArrayList<Document> tmp = new ArrayList<>();

//        if(preserveOrder) {
//            for(int i = 0; i < objectIds.size(); i++)
//                infos.add(null);
//        }

        FindIterable<Document> cursor =
                documentMongoCollection.find(in("_id", objectIds));

        for (Document doc : cursor)
            tmp.add(doc);

        for (ObjectId oId : objectIds) {

            boolean find = false;
            for (Document doc : tmp) {
                if (doc.getObjectId("_id").equals(oId)) {
                    infos.add(doc);
                    find = true;
                    break;
                }
            }

            if (!find)
                return null;
        }

        if (1 == 1)
            return infos;

        if (preserveOrder) {
            int idx, counter = 0;
            for (Document doc : cursor) {
                idx = objectIds.indexOf(doc.getObjectId("_id"));
                infos.set(idx, doc);
                counter++;
            }
            if (counter != objectIds.size())
                return null;
        } else {

        }

        if (infos.size() != objectIds.size())
            return null;

        return infos;
    }

    // read only
    public ArrayList<Document> findByIds(List<Object> objectIds, boolean preserveOrder, Bson project) {

        ArrayList<Document> infos = new ArrayList<>();
        ArrayList<Document> tmp = new ArrayList<>();

//        if(preserveOrder) {
//            for(int i = 0; i < objectIds.size(); i++)
//                infos.add(null);
//        }

        FindIterable<Document> cursor =
                documentMongoCollection.find(in("_id", objectIds)).projection(project);

        for (Document doc : cursor)
            tmp.add(doc);

        for (Object oId : objectIds) {

            boolean find = false;
            for (Document doc : tmp) {
                if (doc.getObjectId("_id").equals(oId)) {
                    infos.add(doc);
                    find = true;
                    break;
                }
            }

            if (!find)
                return null;
        }

        if (1 == 1)
            return infos;

        if (preserveOrder) {
            int idx, counter = 0;
            for (Document doc : cursor) {
                idx = objectIds.indexOf(doc.getObjectId("_id"));
                infos.set(idx, doc);
                counter++;
            }
            if (counter != objectIds.size())
                return null;
        } else {

        }

        if (infos.size() != objectIds.size())
            return null;

        return infos;
    }

    public ArrayList<Document> findPreserveOrderWitNull(String key, List<ObjectId> objectIds) {

        ArrayList<Document> infos = new ArrayList<>();
        for (int i = 0; i < objectIds.size(); i++)
            infos.add(null);

        FindIterable<Document> cursor =
                documentMongoCollection.find(in(key, objectIds));

        int idx, counter = 0;
        for (Document doc : cursor) {
            idx = objectIds.indexOf(doc.getObjectId(key));
            if (idx != -1) {
                infos.set(idx, doc);
                counter++;
            }
        }
        if (counter != objectIds.size()) {
            idx = 0;
            for (Document doc : infos) {
                if (doc == null)
                    infos.set(idx, new Document(key, objectIds.get(idx))
                            .append("_id", new ObjectId())
                    );
                idx++;
            }
        }

        return infos;
    }

    public ArrayList<Document> findByIdsWithNull(List<ObjectId> objectIds) {
        ArrayList<Document> infos = new ArrayList<>();
        FindIterable<Document> cursor =
                documentMongoCollection.find(in("_id", objectIds));

        for (Document doc : cursor)
            infos.add(doc);

        return infos;
    }

    public ArrayList<Document> findByIdsWithNull(List<ObjectId> objectIds, Bson projection) {
        ArrayList<Document> infos = new ArrayList<>();
        FindIterable<Document> cursor =
                documentMongoCollection.find(in("_id", objectIds)).projection(projection);

        for (Document doc : cursor)
            infos.add(doc);

        return infos;
    }

    public void bulkWrite(List<WriteModel<Document>> writes) {
        if (writes.size() > 0)
            documentMongoCollection.bulkWrite(writes);
    }

    public void cleanRemove(Document doc) {
    }

    public void cleanReject(Document doc) {
    }

    public JSONArray distinctTags(String key) {
        DistinctIterable<String> cursor = documentMongoCollection.distinct(key, String.class);

        JSONArray jsonArray = new JSONArray();
        for (String itr : cursor)
            jsonArray.put(itr);

        return jsonArray;
    }

    public JSONArray distinctTagsWithFilter(Bson filter, String key) {
        DistinctIterable<String> cursor = documentMongoCollection.distinct(key, filter, String.class);

        JSONArray jsonArray = new JSONArray();
        for (String itr : cursor)
            jsonArray.put(itr);

        return jsonArray;
    }

    public <T extends BuyerInfoDto> List<T> individualRegistrations(
            Long from, Long to, String studentsKey, Class<T> tClass
    ) {
        List<T> registrations = new ArrayList<>();
        try {
            List<Bson> filters = new ArrayList<>();
            List<Document> cond = new ArrayList<>();

            if (from != null) {
                filters.add(gte(String.format("%s.register_at", studentsKey), from));
                cond.add(new Document("$gte", List.of("$$user.register_at", from)));
            }
            if (to != null) {
                filters.add(lte(String.format("%s.register_at", studentsKey), to));
                cond.add(new Document("$lte", List.of("$$user.register_at", to)));
            }
            if (filters.isEmpty())
                filters.add(exists("_id"));

            MongoCursor<Document> iterator = documentMongoCollection.aggregate(List.of(
                    match(and(filters)),
                    project(
                            new BasicDBObject("title", 1)
                                    .append(studentsKey,
                                            new BasicDBObject("$filter",
                                                    new Document("input", String.format("$%s", studentsKey))
                                                            .append("as", "user")
                                                            .append("cond", new Document("$and", List.of(cond)))
                                            )
                                    )
                    ),
                    unwind(String.format("$%s", studentsKey)),
                    lookup("user", String.format("%s._id", studentsKey), "_id", "userInfo"),
                    unwind("$userInfo"),
                    project(fields(
                            include("title"),
                            computed("refId", "$_id"),
                            computed("registeredAt", String.format("$%s.register_at", studentsKey)),
                            computed("paid", String.format("$%s.paid", studentsKey)),
                            computed("user.id", String.format("$%s._id", studentsKey)),
                            computed("user.firstname", "$userInfo.first_name"),
                            computed("user.lastname", "$userInfo.last_name"),
                            computed("user.nid", "$userInfo.NID"),
                            computed("user.phone", "$userInfo.phone"),
                            computed("user.mail", "$userInfo.mail")
                    ))
            )).iterator();
            iterator.forEachRemaining(document -> {
                try {
                    registrations.add(
                            objectMapper.readValue(document.toJson(), tClass)
                    );
                } catch (JsonProcessingException ignore) {
                }
            });
        } catch (Exception ignore) {
        }

        return registrations.stream().sorted(
                Comparator.comparing(
                        BuyerInfoDto::getRegisteredAt,
                        Comparator.nullsLast(Comparator.naturalOrder())
                ).reversed()
        ).collect(Collectors.toList());
    }
}
