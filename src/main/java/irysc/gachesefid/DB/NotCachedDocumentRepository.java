package irysc.gachesefid.DB;

import static com.mongodb.client.model.Filters.eq;
import static irysc.gachesefid.Main.GachesefidApplication.mongoDatabase;

import com.mongodb.client.*;
import com.mongodb.client.model.*;
import com.mongodb.client.result.*;
import java.util.List;
import org.bson.Document;
import org.bson.conversions.Bson;

public abstract class NotCachedDocumentRepository extends Repository {

    private final MongoCollection<Document> collection;

    protected NotCachedDocumentRepository(String name) {
        collection = mongoDatabase.getCollection(name);
    }

    public AggregateIterable<Document> aggregate(List<? extends Bson> pipeline) {
        return collection.aggregate(pipeline);
    }

    public Document findById(Object id) {
        return collection.find(eq("_id", id)).first();
    }

    public FindIterable<Document> find() {
        return collection.find();
    }

    public FindIterable<Document> find(Bson filter) {
        return collection.find(filter);
    }

    public long countDocuments() {
        return collection.countDocuments();
    }

    public long countDocuments(Bson filter) {
        return collection.countDocuments(filter);
    }

    public void insertOne(Document doc) {
        collection.insertOne(doc);
    }

    public UpdateResult updateOne(Bson filter, Bson update) {
        return collection.updateOne(filter, update);
    }

    public UpdateResult updateOne(Bson filter, Bson update, UpdateOptions options) {
        return collection.updateOne(filter, update, options);
    }

    public UpdateResult replaceOne(Bson filter, Document doc) {
        return collection.replaceOne(filter, doc);
    }

    public UpdateResult replaceOne(Bson filter, Document doc, ReplaceOptions options) {
        return collection.replaceOne(filter, doc, options);
    }

    public Document findOneAndUpdate(Bson filter, Bson update) {
        return collection.findOneAndUpdate(filter, update);
    }

    public DeleteResult deleteOne(Bson filter) {
        return collection.deleteOne(filter);
    }

    public String createIndex(Bson keys, IndexOptions options) {
        return collection.createIndex(keys, options);
    }
}
