package irysc.gachesefid.Controllers.Quiz;

import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

import irysc.gachesefid.Models.OffCodeTypes;
import java.util.List;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class GroupQuizPurchaseControllerTest {

    @Test
    void deduplicatesSelectionAndRejectsEmptyOrInvalidIds() {
        ObjectId id = new ObjectId();
        assertEquals(
            List.of(id),
            GroupQuizPurchaseController.ids(new JSONArray(List.of(id.toHexString(), id.toHexString())))
        );
        assertThrows(IllegalArgumentException.class, () -> GroupQuizPurchaseController.ids(new JSONArray()));
        assertThrows(IllegalArgumentException.class, () ->
            GroupQuizPurchaseController.ids(new JSONArray(List.of("invalid")))
        );
    }

    @Test
    void filtersEachQuizIndependentlyWithoutChangingMembership() {
        ObjectId first = new ObjectId();
        ObjectId second = new ObjectId();
        Set<ObjectId> quiz = Set.of(first);
        assertEquals(List.of(second), GroupQuizPurchaseController.missing(quiz, List.of(first, second)));
        assertEquals(
            List.of(first),
            GroupQuizPurchaseController.missing(
                Set.of(second),
                List.of(first, second)
            )
        );
        assertEquals(1, quiz.size());
        assertTrue(GroupQuizPurchaseController.missing(quiz, List.of(first)).isEmpty());
    }

    @Test
    void appliesPackageThenGroupThenCouponDiscount() {
        assertEquals(
            648,
            GroupQuizPurchaseController.discountedTotal(
                1000,
                10,
                20,
                new Document("type", OffCodeTypes.PERCENT.getName()).append("amount", 10)
            )
        );
        assertEquals(
            620,
            GroupQuizPurchaseController.discountedTotal(
                1000,
                10,
                20,
                new Document("type", OffCodeTypes.VALUE.getName()).append("amount", 100)
            )
        );
        assertEquals(
            0,
            GroupQuizPurchaseController.discountedTotal(
                100,
                0,
                0,
                new Document("type", OffCodeTypes.VALUE.getName()).append("amount", 200)
            )
        );
        assertEquals(
            648,
            GroupQuizPurchaseController.discountedTotal(
                1000,
                10,
                20,
                new Document("type", OffCodeTypes.PERCENT.name()).append("amount", 10)
            )
        );
        assertEquals(0, GroupQuizPurchaseController.discountedTotal(0, 0, 20, null));
    }

    private JSONObject preview() throws Exception {
        return new JSONObject()
            .put("section", "open_exam")
            .put("totalPrice", 1000)
            .put("discount", 100L)
            .put("total", 900)
            .put("wallet", 0.0)
            .put("payable", 900.0)
            .put(
                "quizzes",
                new JSONArray().put(new JSONObject().put("id", "quiz").put("newCount", 9).put("skippedCount", 1))
            );
    }

    @Test
    void acceptsUnchangedPreviewAfterJsonRoundTrip() throws Exception {
        JSONObject actual = preview();
        JSONObject browserCopy = new JSONObject(actual.toString());
        assertTrue(GroupQuizPurchaseController.matchesPurchasePreview(actual, browserCopy));
        browserCopy.put("wallet", 0).put("discount", 100).put("payable", 900);
        assertTrue(GroupQuizPurchaseController.matchesPurchasePreview(actual, browserCopy));
        actual.put("wallet", 0.25).put("payable", 899.75);
        assertTrue(GroupQuizPurchaseController.matchesPurchasePreview(actual, new JSONObject(actual.toString())));
    }

    @Test
    void rejectsChangedPriceWalletOrRegistrations() throws Exception {
        JSONObject actual = preview();
        for (String field : List.of("totalPrice", "discount", "total", "wallet", "payable")) {
            JSONObject changed = preview().put(field, 123);
            assertFalse(GroupQuizPurchaseController.matchesPurchasePreview(actual, changed), field);
        }
        JSONObject changed = preview();
        changed.getJSONArray("quizzes").getJSONObject(0).put("newCount", 8);
        assertFalse(GroupQuizPurchaseController.matchesPurchasePreview(actual, changed));
        changed = preview();
        changed.getJSONArray("quizzes").getJSONObject(0).put("skippedCount", 2);
        assertFalse(GroupQuizPurchaseController.matchesPurchasePreview(actual, changed));
        changed = preview();
        changed.getJSONArray("quizzes").getJSONObject(0).put("id", "other");
        assertFalse(GroupQuizPurchaseController.matchesPurchasePreview(actual, changed));
        assertFalse(GroupQuizPurchaseController.matchesPurchasePreview(actual, preview().put("section", "gach_exam")));
        assertFalse(GroupQuizPurchaseController.matchesPurchasePreview(actual, new JSONObject()));
        assertFalse(GroupQuizPurchaseController.matchesPurchasePreview(actual, preview().put("wallet", "0")));
    }
}
