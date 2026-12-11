package irysc.gachesefid.Service.psychology.validation;

import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;

final class HollandValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        JSONArray questions = exam.getJSONArray("questions");
        JSONObject dimensions = new JSONObject();
        int[] raw = new int[6];
        for (int j = 0; j < answers.length; j++) if (answers[j] == 1) raw[
            questions.getJSONObject(j).getInt("dimension") - 1
        ]++;
        int max = Arrays.stream(raw).max().getAsInt(),
            ties = 0;
        double[] mizan = new double[6];
        int[][] table = {
            { 4, 3, 2, 1, 2, 3 },
            { 3, 4, 3, 2, 1, 2 },
            { 2, 3, 4, 3, 2, 1 },
            { 1, 2, 3, 4, 3, 2 },
            { 2, 1, 2, 3, 4, 3 },
            { 3, 2, 1, 2, 3, 4 },
        };
        for (int j = 0; j < 6; j++) if (raw[j] == max) {
            ties++;
            for (int k = 0; k < 6; k++) mizan[k] += table[j][k];
        }
        String[] names = { "واقع‌گرا", "جستجوگر", "هنری", "اجتماعی", "متهور", "قراردادی" };
        for (int j = 0; j < 6; j++) {
            int lower = 0,
                equal = 0;
            for (int k = 0; k < 6; k++) {
                if (raw[k] < raw[j]) lower++;
                if (raw[k] == raw[j]) equal++;
            }
            mizan[j] = mizan[j] / ties + lower + (equal + 1) / 2.0;
            dimensions.put(names[j], raw[j]);
        }
        double math = (mizan[1] + mizan[0]) / 2,
            science = (mizan[1] + mizan[3]) / 2,
            human = (2 * mizan[3] + mizan[2] + mizan[4] + mizan[5]) / 5;
        JSONObject education = new JSONObject()
            .put("علوم ریاضی", math)
            .put("علوم تجربی", science)
            .put("علوم انسانی", human)
            .put("خدمات", (.5 * human + mizan[0] + mizan[5]) / 3)
            .put("صنعت", (.5 * math + mizan[0] + mizan[5]) / 3)
            .put("کشاورزی", (.5 * science + mizan[0] + mizan[5]) / 3);
        return new JSONObject()
            .put("dimensions", dimensions)
            .put("education", education)
            .put("preview", true);
    }
}
