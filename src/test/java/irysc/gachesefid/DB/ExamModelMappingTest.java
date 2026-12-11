package irysc.gachesefid.DB;

import com.mongodb.MongoClientSettings;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.Models.LaunchMode;
import irysc.gachesefid.entity.quiz.separated.*;
import org.bson.Document;
import org.bson.types.Binary;
import org.bson.types.ObjectId;
import org.bson.types.Decimal128;
import org.bson.BsonTimestamp;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ExamModelMappingTest {
    @Test
    void binaryAnswersAndUnknownFieldsSurviveWithoutSharingMutableData() {
        Binary answers = new Binary((byte) 0x80, new byte[] {0, 65, -1});
        Document legacy = new Document("_id", "string-exam").append("title", "title")
            .append("custom_settings", new Document("enabled", true).append("nullable", null))
            .append("students", List.of(new Document("_id", "string-student")
                .append("answers", answers).append("answers_revision", 9007199254740993L)
                .append("custom_registration", new Document("value", 7))));
        ExamRecord record = ExamRecord.fromLegacyMap(legacy);
        assertEquals(legacy, ExamStorage.document(record.toLegacyMap()));
        assertEquals("string-exam", record.getMetadata().getId());
        ExamAnswers typed = record.getStudents().get(0).getAttempt().getAnswers();
        assertEquals((byte) 0x80, typed.getEncodedAnswers().getType());
        assertEquals(9007199254740993L, record.getStudents().get(0).getAttempt().getAnswersRevision());
        answers.getData()[0] = 42;
        assertEquals(0, typed.getEncodedAnswers().getData()[0]);
        ExamRecord copy = record.copy();
        copy.getStudents().get(0).getAttempt().getAnswers().getEncodedAnswers().getData()[1] = 0;
        assertEquals(65, typed.getEncodedAnswers().getData()[1]);
    }

    @Test
    void essayFilesAndEncodedStatisticsHaveVisibleModelFields() {
        ObjectId question = new ObjectId();
        Document essay = new Document("question_id", question).append("answer", "")
            .append("answer_at", 123L).append("unknown_mark", 4);
        Document file = new Document("question_id", new ObjectId()).append("answer", "saved.jpg").append("type", "file");
        Document legacy = new Document("_id", new ObjectId()).append("students", List.of(
            new Document("_id", new ObjectId()).append("answers", List.of(essay, file))
                .append("lessons", List.of(new Document("_id", "lesson").append("stat", new Binary(new byte[] {1, 2}))))))
            .append("ranking_list", List.of(new Document("user_id", "user").append("stat", new Binary(new byte[] {3}))))
            .append("question_stat", List.of(new Binary(new byte[] {0, 1, 2})))
            .append("general_stat", new Document("lessons", List.of(new Document("avg", 4.5).append("name", "lesson"))));
        ExamRecord record = ExamRecord.fromLegacyMap(legacy);
        ExamTashrihiAnswer answer = record.getStudents().get(0).getAttempt().getAnswers().getTashrihiAnswers().get(0);
        assertEquals(question, answer.getQuestionId());
        assertEquals("", answer.getAnswer());
        assertEquals(123L, answer.getAnswerAt());
        assertEquals("file", record.getStudents().get(0).getAttempt().getAnswers().getTashrihiAnswers().get(1).getType());
        assertEquals("lesson", record.getReport().getGeneralStat().getLessons().get(0).getName());
        assertEquals("user", record.getReport().getRankingList().get(0).getUserId());
        Document storedReport = ExamStorage.document(record.getReport().toMap());
        Document ranking = storedReport.getList("ranking_list", Document.class).get(0);
        assertEquals("user", ranking.getString("user_id"));
        assertFalse(ranking.containsKey("_id"));
        assertEquals(legacy, ExamStorage.document(record.toLegacyMap()));
    }

    @Test
    void storedRankingUsesCanonicalUserIdsAndTypedReportStatus() {
        ObjectId user = new ObjectId();
        Document stored = new Document("ranking_list", List.of(new Document("user_id", user)))
            .append("report_status", "ready");
        ExamReportData report = StorageModel.fromMap(stored, ExamReportData.class);
        assertEquals(user, report.getRankingList().get(0).getUserId());
        assertEquals(ExamReportStatus.READY, report.getReportStatus());
        assertEquals(stored, ExamStorage.document(report.toMap()));
        assertThrows(IllegalArgumentException.class, () -> StorageModel.fromMap(new Document("report_status", "unknown"), ExamReportData.class));
    }

    @Test
    void explicitNullMissingAndDeletedFieldsKeepTheirMeaning() {
        ExamAttemptData absent = new ExamAttemptData();
        ExamAttemptData explicitNull = StorageModel.fromMap(Collections.singletonMap("start_at", null), ExamAttemptData.class);
        assertFalse(absent.toMap().containsKey("start_at"));
        assertTrue(explicitNull.toMap().containsKey("start_at"));
        assertNotEquals(absent, explicitNull);
        ExamAttemptData initial = StorageModel.fromMap(Collections.singletonMap("start_at", 123L), ExamAttemptData.class);
        assertNull(StorageModel.mergeChanges(initial, explicitNull, initial).getStartAt());
        assertTrue(StorageModel.mergeChanges(initial, explicitNull, initial).toMap().containsKey("start_at"));
        assertFalse(StorageModel.mergeChanges(initial, absent, initial).toMap().containsKey("start_at"));
        assertThrows(ConcurrentModificationException.class, () -> StorageModel.mergeChanges(absent, explicitNull, initial));
        Document legacy = new Document("_id", "exam").append("students", null).append("questions", null);
        assertEquals(legacy, ExamStorage.document(ExamRecord.fromLegacyMap(legacy).toLegacyMap()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void nativeBsonValuesAndNumericTypesSurviveMappingWithoutMutableAliases() {
        ObjectId id = new ObjectId();
        Date date = new Date(123456789L);
        Binary binary = new Binary((byte) 0x80, new byte[] {1, 2, 3});
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("id", id);
        values.put("date", date);
        values.put("binary", binary);
        values.put("timestamp", new BsonTimestamp(123, 4));
        values.put("decimal128", Decimal128.parse("1234567890.123456789"));
        values.put("bigInteger", new BigInteger("123456789012345678901234567890"));
        values.put("bigDecimal", new BigDecimal("1234567890.1234567890123456789"));
        values.put("long", 9007199254740993L);
        values.put("float", 1.25f);
        values.put("byte", (byte) 7);
        values.put("short", (short) 8);
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("_id", id);
        source.put("score", values.get("bigDecimal"));
        source.put("stat", values);
        source.put("unknown", values);
        ExamStatistics mapped = StorageModel.fromMap(source, ExamStatistics.class);
        Map<String, Object> stored = mapped.toMap();
        assertEquals(source, stored);
        assertTrue(mapped.getId() instanceof ObjectId);
        assertTrue(mapped.getScore() instanceof BigDecimal);
        Map<String, Object> stat = (Map<String, Object>) mapped.getStat();
        for (String key : values.keySet()) assertEquals(values.get(key).getClass(), stat.get(key).getClass());
        assertNotSame(date, stat.get("date"));
        assertNotSame(binary, stat.get("binary"));
        date.setTime(0);
        binary.getData()[0] = 9;
        assertEquals(new Date(123456789L), stat.get("date"));
        assertEquals(1, ((Binary) stat.get("binary")).getData()[0]);
        ((Map<String, Object>) stored.get("stat")).put("added", true);
        assertFalse(stat.containsKey("added"));
        ((Binary) ((Map<String, Object>) stored.get("unknown")).get("binary")).getData()[1] = 9;
        assertEquals(2, ((Binary) ((Map<String, Object>) mapped.toMap().get("unknown")).get("binary")).getData()[1]);
    }

    @Test
    void numericConversionsAndNestedGenericListsKeepTheirStoredTypes() {
        List<Number> numbers = Arrays.asList((byte) 1, (short) 2, 3, 9007199254740993L, 4.5f, 6.75,
            new BigDecimal("1234567890.1234567890123456789"), null);
        ObjectId question = new ObjectId();
        Document source = new Document("_id", "string-exam").append("start", 123.75)
            .append("duration", 42L).append("rate", 4.5f)
            .append("questions", new Document("_ids", Arrays.asList(question, "string-question", null))
                .append("marks", numbers).append("choices_counts", Arrays.asList(4L, 5.75, null))
                .append("uploadable_list", Arrays.asList(true, false, null)));
        ExamMetadata mapped = StorageModel.fromMap(source, ExamMetadata.class);
        assertEquals("string-exam", mapped.getId());
        assertEquals(123L, mapped.getStart());
        assertEquals(42, mapped.getDuration());
        assertTrue(mapped.getRate() instanceof Float);
        assertEquals(Arrays.asList(question, "string-question", null), mapped.getQuestions().getIds());
        assertEquals(numbers, mapped.getQuestions().getMarks());
        for (int i = 0; i < numbers.size() - 1; i++)
            assertEquals(numbers.get(i).getClass(), mapped.getQuestions().getMarks().get(i).getClass());
        assertEquals(Arrays.asList(4, 5, null), mapped.getQuestions().getChoicesCounts());
        assertEquals(Arrays.asList(true, false, null), mapped.getQuestions().getUploadableList());
    }

    @Test
    void onlyAnnotatedNamesBindFieldsAndUnknownNullsRemainPresent() {
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("start_at", null);
        source.put("startAt", 123L);
        source.put("additionalFields", List.of("a"));
        source.put("presentFields", null);
        source.put("unknown", null);
        ExamAttemptData mapped = StorageModel.fromMap(source, ExamAttemptData.class);
        assertNull(mapped.getStartAt());
        assertEquals(source, mapped.toMap());
        Map<String, Object> nested = new LinkedHashMap<>();
        nested.put("marks", null);
        nested.put("unknown", null);
        ExamMetadata metadata = StorageModel.fromMap(Collections.singletonMap("questions", nested), ExamMetadata.class);
        assertEquals(nested, metadata.getQuestions().toMap());
        assertFalse(metadata.getQuestions().toMap().containsKey("answers"));
    }

    @Test
    void answerRepresentationsAndExplicitNullsKeepTheirExistingMeaning() {
        for (Object answers : Arrays.asList(new Binary(new byte[] {0, 65, -1}), Collections.emptyList(), null)) {
            Map<String, Object> source = Collections.singletonMap("answers", answers);
            ExamAttemptData mapped = StorageModel.fromMap(source, ExamAttemptData.class);
            assertEquals(StorageModel.copyMap(source), mapped.toMap());
        }
        ExamAttemptData mapped = StorageModel.fromMap(Collections.singletonMap("answers", new byte[] {0, 65, -1}), ExamAttemptData.class);
        assertArrayEquals(new byte[] {0, 65, -1}, mapped.getAnswers().getEncodedAnswers().getData());
    }

    @Test
    void unsupportedAnswerRepresentationsAreRejected() {
        for (Object answers : Arrays.asList("unsupported-answer", List.of(1, 2), new Document("custom", true), 42, true,
                Arrays.asList(new Document("answer", "essay"), "unexpected"), Collections.singletonList(null))) {
            assertThrows(IllegalArgumentException.class,
                () -> StorageModel.fromMap(Collections.singletonMap("answers", answers), ExamAttemptData.class));
        }
    }

    @Test
    void incompatibleScalarValuesAreNotSilentlyCoerced() {
        assertThrows(IllegalArgumentException.class, () -> StorageModel.fromMap(Collections.singletonMap("title", 123), ExamMetadata.class));
        assertThrows(IllegalArgumentException.class, () -> StorageModel.fromMap(Collections.singletonMap("visibility", "true"), ExamMetadata.class));
        assertThrows(IllegalArgumentException.class, () -> StorageModel.fromMap(Collections.singletonMap("start_at", "123"), ExamAttemptData.class));
        assertThrows(IllegalArgumentException.class, () -> StorageModel.fromMap(Collections.singletonMap("answers_revision", "123"), ExamAttemptData.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void immutableMetadataPreservesBsonValuesUnknownFieldsAndExplicitNulls() {
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("date", new Date(123L));
        extra.put("timestamp", new BsonTimestamp(123, 4));
        extra.put("decimal128", Decimal128.parse("123.456"));
        extra.put("binary", new Binary((byte) 0x80, new byte[] {1, 2}));
        extra.put("numeric", new BigDecimal("1234567890.123456789"));
        Document source = new Document("_id", "string-exam").append("title", null).append("unknown", extra)
            .append("tags", Arrays.asList("tag", null)).append("rate", 1.25f)
            .append("questions", new Document("_ids", Arrays.asList("string-question", null))
                .append("marks", Arrays.asList(3, 9007199254740993L, null)).append("answers", null));
        ExamMetadata mutable = StorageModel.fromMap(source, ExamMetadata.class);
        ImmutableExamMetadata immutable = ImmutableExamMetadata.from(mutable);
        Map<String, Object> expected = mutable.toMap();
        assertEquals(expected, immutable.toMap());
        assertEquals(expected, immutable.mutableCopy().toMap());
        assertTrue(immutable.getRate() instanceof Float);
        assertEquals(Arrays.asList("tag", null), immutable.getTags());
        assertEquals(Arrays.asList("string-question", null), immutable.getQuestions().getIds());
        assertTrue(immutable.toMap().containsKey("title"));
        assertFalse(immutable.toMap().containsKey("start"));
        mutable.getTags().clear();
        Map<String, Object> detached = immutable.toMap();
        Map<String, Object> detachedExtra = (Map<String, Object>) detached.get("unknown");
        ((Date) detachedExtra.get("date")).setTime(999L);
        ((Binary) detachedExtra.get("binary")).getData()[0] = 9;
        assertEquals(expected, immutable.toMap());
    }

    @Test
    void metadataModesKeepTheirExistingStoredValues() {
        for (KindQuiz mode : KindQuiz.values()) {
            for (LaunchMode launchMode : LaunchMode.values()) {
                Document source = new Document("mode", mode.getName()).append("launch_mode", launchMode.getName());
                ExamMetadata metadata = StorageModel.fromMap(source, ExamMetadata.class);
                assertSame(mode, metadata.getMode());
                assertSame(launchMode, metadata.getLaunchMode());
                assertEquals(source, ExamStorage.document(metadata.toMap()));
                ImmutableExamMetadata immutable = ImmutableExamMetadata.from(metadata);
                assertSame(mode, immutable.getMode());
                assertSame(launchMode, immutable.getLaunchMode());
                assertEquals(source, ExamStorage.document(immutable.mutableCopy().toMap()));
            }
        }
        Document explicitNulls = new Document("mode", null).append("launch_mode", null);
        assertEquals(explicitNulls, ExamStorage.document(StorageModel.fromMap(explicitNulls, ExamMetadata.class).toMap()));
        assertTrue(StorageModel.fromMap(new Document(), ExamMetadata.class).toMap().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> StorageModel.fromMap(new Document("mode", "invalid"), ExamMetadata.class));
        assertThrows(IllegalArgumentException.class, () -> StorageModel.fromMap(new Document("launch_mode", "invalid"), ExamMetadata.class));
    }

    @Test
    void enumValuesKeepTheExistingDatabaseDiscriminators() {
        for (AllKindQuiz kind : List.of(AllKindQuiz.OPEN, AllKindQuiz.IRYSC)) {
            assertEquals(kind.getName(), ExamStorage.row(kind, "exam", "student", new Document()).getString("exam_type"));
            assertTrue(ExamStorage.key(kind, "exam", "student")
                .toBsonDocument(Document.class, MongoClientSettings.getDefaultCodecRegistry()).toJson().contains(kind.getName()));
        }
    }
}
