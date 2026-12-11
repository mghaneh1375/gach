package irysc.gachesefid.Dto.Quiz;

import lombok.AllArgsConstructor;
import org.json.JSONArray;
import org.json.JSONObject;

@AllArgsConstructor
public class ExamParticipantsResponse {
    private final JSONArray rows;
    private final long total;
    private final long registered;
    private final int pageIndex;
    private final int pageSize;

    public JSONObject toJSON() {
        return new JSONObject()
                .put("rows", rows)
                .put("total", total)
                .put("registered", registered)
                .put("pageIndex", pageIndex)
                .put("pageSize", pageSize)
                .put("hasNextPage", (long) pageIndex * pageSize < total);
    }
}
