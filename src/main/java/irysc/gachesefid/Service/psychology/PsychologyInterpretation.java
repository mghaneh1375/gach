package irysc.gachesefid.Service.psychology;

import irysc.gachesefid.Models.PsychologyExam;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.stereotype.Service;

/**
 * Startup-loaded content; never exposes the shared mutable JSON catalog.
 */
@Service
public class PsychologyInterpretation {

    private final JSONObject catalog;
    private static final Set<String> PRESENTATION = Set.of("interpretation", "notes", "report", "interpretationVersion");

    public PsychologyInterpretation() {
        try (InputStream in = getClass().getResourceAsStream("/psychology/student-exploration-v1.json")) {
            if (in == null) throw new IllegalArgumentException("Missing student exploration catalog");
            catalog = new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            validateCatalog();
        } catch (Exception e) {
            throw new IllegalStateException("Invalid psychology interpretation catalog: " + e.getMessage(), e);
        }
    }

    private void validateCatalog() {
        catalog.getString("version");
        Map<String, Integer> bandCounts = Map.of("beckDepression", 5, "beckAnxiety", 4, "CDI", 3, "RCMAS", 2, "cannor", 5, "GHQ", 4, "hermans", 2);
        for (String key : List.of("dimension", "relative", "balanced", "validity", "limitation", "reflection", "raven", "practice", "mbti", "tie", "fallback", "unavailable"))
            text(key);
        catalog.getString("dimensionDefault");
        for (String key : List.of("I", "E", "N", "S", "F", "T", "P", "J"))
            catalog.getJSONObject("mbtiPreferences").getString(key);
        catalog.getJSONObject("lassiText").getString("practice");
        catalog.getJSONObject("lassiText").getString("maintain");
        validateTemplates(catalog.getJSONObject("reportText"));
        for (PsychologyExam exam : PsychologyExam.values()) {
            JSONObject entry = catalog.getJSONObject("interpretations").getJSONObject(exam.getCode());
            entry.getString("title");
            entry.getString("intro");
            int count = bandCounts.getOrDefault(exam.getCode(), 0);
            if (entry.getJSONArray("bands").length() != count)
                throw new IllegalArgumentException("Incorrect band count for " + exam);
            for (int i = 0; i < count; i++)
                if (entry.getJSONArray("bands").getString(i).isBlank())
                    throw new IllegalArgumentException("Empty band for " + exam);
            JSONArray presets = entry.getJSONArray("presets");
            if (presets.length() != Math.max(1, count))
                throw new IllegalArgumentException("Missing presets for " + exam);
            for (int i = 0; i < presets.length(); i++)
                catalog.getJSONObject("presets").getJSONObject(presets.getString(i));
        }
        for (String code : keys(catalog.getJSONObject("dimensionContent"))) {
            JSONObject dimensions = catalog.getJSONObject("dimensionContent").getJSONObject(code);
            for (String name : keys(dimensions)) {
                JSONObject dimension = dimensions.getJSONObject(name);
                dimension.getString("description");
                catalog.getJSONObject("goals").getJSONObject(dimension.getString("goal"));
            }
        }
        Set<String> resources = ids(catalog.getJSONArray("resources"));
        Set<String> activities = ids(catalog.getJSONArray("activities"));
        JSONObject pools = catalog.getJSONObject("recommendationPools");
        JSONObject topicNames = catalog.getJSONObject("recommendationText").getJSONObject("topicNames");
        catalog.getJSONObject("recommendationText").getString("reason");
        for (PsychologyExam exam : PsychologyExam.values()) {
            JSONArray topics = catalog.getJSONObject("examTopics").getJSONArray(exam.getCode());
            if (topics.length() == 0) throw new IllegalArgumentException("Missing recommendation topics for " + exam);
            for (int i = 0; i < topics.length(); i++) pools.getJSONObject(topics.getString(i));
        }
        for (String code : keys(catalog.getJSONObject("dimensionTopics"))) {
            JSONObject mapping = catalog.getJSONObject("dimensionTopics").getJSONObject(code);
            for (String name : keys(mapping)) pools.getJSONObject(mapping.getString(name));
        }
        for (String preference : keys(catalog.getJSONObject("mbtiTopics"))) pools.getJSONObject(catalog.getJSONObject("mbtiTopics").getString(preference));
        for (String topic : keys(pools)) {
            JSONObject pool = pools.getJSONObject(topic);
            topicNames.getString(topic);
            catalog.getJSONObject("goals").getJSONObject(pool.getString("goal"));
            for (String kind : List.of("books", "watch", "activities", "podcast")) {
                JSONArray refs = pool.optJSONArray(kind);
                for (int i = 0; refs != null && i < refs.length(); i++) {
                    String id = refs.getString(i);
                    if (!(kind.equals("activities") ? activities : resources).contains(id)) throw new IllegalArgumentException("Unknown topic recommendation: " + id);
                    if (!kind.equals("activities") && !resource(id, false).getString("kind").equals(kind.equals("books") ? "book" : kind)) throw new IllegalArgumentException("Incorrect recommendation kind: " + id);
                }
            }
        }
        JSONObject presets = catalog.getJSONObject("presets");
        for (String id : keys(presets)) {
            JSONObject preset = presets.getJSONObject(id);
            for (String field : List.of("books", "watch", "podcast", "activities", "goals")) {
                JSONArray refs = preset.optJSONArray(field);
                for (int i = 0; refs != null && i < refs.length(); i++) {
                    String ref = refs.getString(i);
                    boolean exists = field.equals("goals") ? catalog.getJSONObject("goals").has(ref.toString())
                            : (field.equals("activities") ? activities : resources).contains(ref.toString());
                    if (!exists) throw new IllegalArgumentException("Unknown " + field + " reference: " + ref);
                }
            }
        }
    }

    private void validateTemplates(JSONObject templates) {
        Set<String> allowed = Set.of("name", "value", "description", "count", "total", "age", "iq", "practice", "type", "pairs");
        for (String key : keys(templates)) {
            Matcher matcher = Pattern.compile("\\{([^{}]+)\\}").matcher(templates.getString(key));
            while (matcher.find()) if (!allowed.contains(matcher.group(1)))
                throw new IllegalArgumentException("Unsupported placeholder in " + key + ": " + matcher.group(1));
        }
    }

    private Set<String> ids(JSONArray entries) {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < entries.length(); i++) {
            String id = entries.getJSONObject(i).getString("id");
            if (!ids.add(id)) throw new IllegalArgumentException("Duplicate resource: " + id);
        }
        return ids;
    }

    private Set<String> keys(JSONObject object) {
        Set<String> keys = new TreeSet<>();
        object.keys().forEachRemaining(k -> keys.add((String) k));
        return keys;
    }

    private boolean hasStage(JSONArray stages, String stage) {
        for (int i = 0; i < stages.length(); i++) if (stages.getString(i).equals(stage)) return true;
        return false;
    }

    public JSONObject facts(JSONObject result) {
        JSONObject copy = new JSONObject(result.toString());
        PRESENTATION.forEach(copy::remove);
        return copy;
    }

    private String text(String key) {
        return catalog.getJSONObject("reportText").getString(key);
    }

    private String fill(String template, String... values) {
        for (int i = 0; i < values.length; i += 2) template = template.replace("{" + values[i] + "}", values[i + 1]);
        return template;
    }

    // These are the existing software boundaries, not new clinical norms.
    private int band(String code, int total) {
        switch (code) {
            case "beckDepression":
                return total <= 10 ? 0 : total <= 13 ? 1 : total <= 19 ? 2 : total <= 28 ? 3 : 4;
            case "beckAnxiety":
                return total < 8 ? 0 : total < 16 ? 1 : total < 26 ? 2 : 3;
            case "CDI":
                return total <= 8 ? 0 : total <= 19 ? 1 : 2;
            case "RCMAS":
                return total < 19 ? 0 : 1;
            case "cannor":
                return total <= 20 ? 0 : total <= 30 ? 1 : total <= 40 ? 2 : total <= 50 ? 3 : 4;
            case "GHQ":
                return total <= 21 ? 0 : total <= 42 ? 1 : total <= 63 ? 2 : 3;
            case "hermans":
                return total < 65 ? 0 : 1;
            default:
                return 0;
        }
    }

    private List<String> recommendationTopics(String code, JSONObject scores, JSONObject dimensions, boolean validity) {
        Set<String> topics = new LinkedHashSet<>();
        if (validity) return List.of("calm", "selfworth");
        JSONObject mappings = catalog.getJSONObject("dimensionTopics").optJSONObject(code);
        if (mappings != null && dimensions.length() > 0) {
            List<String> names = new ArrayList<>(keys(dimensions));
            // Eysenck scales have different item counts: do not rank their raw totals against each other.
            if (!code.equals("izenk")) {
                names.sort((a, b) -> {
                    int comparison = Double.compare(dimensions.optDouble(a), dimensions.optDouble(b));
                    if (!code.equals("LASSI")) comparison = -comparison;
                    return comparison == 0 ? a.compareTo(b) : comparison;
                });
            }
            for (int i = 0; i < names.size(); i++) {
                if (!code.equals("izenk") && i >= 2 && dimensions.optDouble(names.get(i)) != dimensions.optDouble(names.get(1))) break;
                String topic = mappings.optString(names.get(i));
                if (!topic.isEmpty()) topics.add(topic);
            }
        }
        if (code.equals("MBTI")) for (char preference : scores.optString("type").toCharArray()) {
            String topic = catalog.getJSONObject("mbtiTopics").optString(String.valueOf(preference));
            if (!topic.isEmpty()) topics.add(topic);
        }
        // Exam defaults are only needed when no usable profile is available.
        if (topics.isEmpty()) {
            JSONArray defaults = catalog.getJSONObject("examTopics").getJSONArray(code);
            for (int i = 0; i < defaults.length(); i++) topics.add(defaults.getString(i));
        }
        return new ArrayList<>(topics);
    }

    private int recommendationSeed(String code, JSONObject scores, JSONObject dimensions) {
        StringBuilder key = new StringBuilder(code).append(':').append(scores.opt("total")).append(':').append(scores.optString("type"));
        for (String dimension : keys(dimensions)) key.append('|').append(dimension).append('=').append(dimensions.opt(dimension));
        JSONObject flags = scores.optJSONObject("flags");
        if (flags != null) for (String flag : keys(flags)) key.append('|').append(flag).append('=').append(flags.opt(flag));
        key.append(':').append(scores.opt("age"));
        return key.toString().hashCode();
    }

    private JSONObject resource(String id, boolean activity) {
        JSONArray entries = catalog.getJSONArray(activity ? "activities" : "resources");
        for (int i = 0; i < entries.length(); i++) if (entries.getJSONObject(i).getString("id").equals(id)) return entries.getJSONObject(i);
        throw new IllegalArgumentException("Unknown recommendation: " + id);
    }

    private JSONArray recommendations(String code, JSONObject scores, JSONObject dimensions, JSONObject preset, int band, boolean validity) {
        List<String> topics = recommendationTopics(code, scores, dimensions, validity);
        boolean gentle = validity || (Set.of("beckDepression", "beckAnxiety", "CDI", "RCMAS", "cannor", "GHQ").contains(code) && band >= 2)
            || (code.equals("RCMAS") && band == 1);
        int seed = recommendationSeed(code, scores, dimensions);
        JSONArray recommendations = new JSONArray();
        Set<String> selected = new HashSet<>();
        for (String kind : List.of("books", "watch", "activities", "podcast")) {
            Map<String, String> candidates = new LinkedHashMap<>();
            for (String topic : topics) {
                JSONArray refs = catalog.getJSONObject("recommendationPools").getJSONObject(topic).optJSONArray(kind);
                for (int i = 0; refs != null && i < refs.length(); i++) candidates.putIfAbsent(refs.getString(i), topic);
            }
            // Keep existing curated presets available as fallbacks when no matching pool item is suitable.
            if (candidates.isEmpty()) {
                JSONArray refs = preset.optJSONArray(kind);
                for (int i = 0; refs != null && i < refs.length(); i++) candidates.put(refs.getString(i), topics.get(0));
            }
            List<String> eligible = new ArrayList<>();
            for (String id : candidates.keySet()) {
                JSONObject item = resource(id, kind.equals("activities"));
                JSONArray stages = item.optJSONArray("stages");
                int age = scores.optInt("age");
                boolean ageSuitable = stages != null && (code.equals("childRaven") || age > 0 && age < 12 ? hasStage(stages, "primary")
                    : age >= 15 ? hasStage(stages, "high") : age >= 12 ? hasStage(stages, "middle")
                    : hasStage(stages, "middle") && hasStage(stages, "high"));
                if (ageSuitable && !selected.contains(id) && (!gentle || !item.optBoolean("sensitive"))) eligible.add(id);
            }
            if (eligible.isEmpty()) continue;
            String id = eligible.get(Math.floorMod(Objects.hash(seed, kind), eligible.size()));
            JSONObject item = new JSONObject(resource(id, kind.equals("activities")).toString());
            if (kind.equals("activities")) item.put("kind", "activity");
            String topic = candidates.get(id);
            String reason = fill(catalog.getJSONObject("recommendationText").getString("reason"),
                "topic", catalog.getJSONObject("recommendationText").getJSONObject("topicNames").getString(topic),
                "why", item.optString("why"));
            recommendations.put(item.put("reason", reason).put("topic", topic));
            selected.add(id);
        }
        return recommendations;
    }

    public JSONObject render(JSONObject exam, JSONObject scores) {
        JSONObject out = facts(scores);
        String rawCode = exam.optString("code", exam.optString("id"));
        String code = PsychologyExam.fromCode(rawCode).map(PsychologyExam::getCode).orElse(rawCode);
        JSONObject entry = catalog.getJSONObject("interpretations").optJSONObject(code);
        if (entry == null) return out.put("interpretation", text("fallback")).put("notes", new JSONArray());
        JSONArray notes = new JSONArray(), insights = new JSONArray();
        String overview = entry.getString("intro");
        JSONArray bands = entry.getJSONArray("bands");
        int selected = band(code, out.optInt("total"));
        if (bands.length() > 0 && out.has("total")) overview += "\n\n" + bands.getString(selected);
        JSONObject dimensions = out.optJSONObject("dimensions");
        if (dimensions == null) dimensions = new JSONObject();
        JSONObject descriptions = catalog.getJSONObject("dimensionContent").optJSONObject(code);
        List<String> names = new ArrayList<>(keys(dimensions));
        Collections.sort(names);
        // Only compare dimensions with the same scale; never compare Raven IQ or different clinical subscales.
        boolean comparable = Set.of("neo", "gardner", "haland", "LASSI").contains(code);
        double max = names.stream().mapToDouble(n -> out.getJSONObject("dimensions").optDouble(n)).max().orElse(0);
        double min = names.stream().mapToDouble(n -> out.getJSONObject("dimensions").optDouble(n)).min().orElse(0);
        int tied = 0;
        String leadingGoal = null;
        for (String name : names) {
            JSONObject description = descriptions == null ? null : descriptions.optJSONObject(name);
            String detail = description == null ? catalog.getString("dimensionDefault") : description.getString("description");
            if (code.equals("LASSI"))
                detail += " " + catalog.getJSONObject("lassiText").getString(dimensions.getDouble(name) >= 24 ? "maintain" : "practice");
            if (code.equals("neo") && description != null && max != min) {
                if (dimensions.getDouble(name) == max) detail += " " + description.optString("higher");
                if (dimensions.getDouble(name) == min) detail += " " + description.optString("lower");
            }
            String sentence = fill(text("dimension"), "name", name, "value", dimensions.get(name).toString(), "description", detail);
            if (comparable && dimensions.getDouble(name) == max) {
                tied++;
                sentence += " " + fill(text("relative"), "name", name);
                if (!code.equals("LASSI") && description != null && leadingGoal == null)
                    leadingGoal = description.getString("goal");
            }
            if (code.equals("LASSI") && dimensions.getDouble(name) == min && description != null && leadingGoal == null)
                leadingGoal = description.getString("goal");
            insights.put(new JSONObject().put("dimension", name).put("score", dimensions.get(name)).put("text", sentence));
            notes.put(sentence);
        }
        if (comparable && tied > 1) notes.put(text("balanced"));
        if (code.endsWith("Raven")) {
            int inferredScored = 0, inferredPractice = 0;
            JSONArray questions = exam.optJSONArray("questions");
            if (questions != null) for (int i = 0; i < questions.length(); i++) {
                if (questions.getJSONObject(i).optBoolean("practice")) inferredPractice++;
                else inferredScored++;
            }
            int practiceCount = out.optInt("practiceQuestionCount", inferredPractice);
            overview += "\n\n" + fill(text("raven"), "count", out.has("scoredQuestionCount") ? out.get("scoredQuestionCount").toString() : questions == null ? text("unavailable") : String.valueOf(inferredScored),
                    "total", String.valueOf(out.optInt("total")), "age", out.has("age") ? out.get("age").toString() : exam.has("age") ? exam.get("age").toString() : text("unavailable"), "iq", dimensions.has("هوش‌بهر") ? dimensions.get("هوش‌بهر").toString() : text("unavailable"));
            if (practiceCount > 0) notes.put(fill(text("practice"), "practice", String.valueOf(practiceCount)));
        }
        if (code.equals("MBTI")) {
            String type = out.optString("type");
            StringBuilder description = new StringBuilder();
            for (char c : type.toCharArray())
                description.append(catalog.getJSONObject("mbtiPreferences").optString(String.valueOf(c))).append(' ');
            overview += "\n\n" + fill(text("mbti"), "type", type, "description", description.toString());
            List<String> ties = new ArrayList<>();
            for (String pair : List.of("IE", "NS", "FT", "PJ"))
                if (dimensions.has(pair.substring(0, 1)) && dimensions.has(pair.substring(1)) && dimensions.getInt(pair.substring(0, 1)) == dimensions.getInt(pair.substring(1)))
                    ties.add(pair);
            if (!ties.isEmpty()) notes.put(fill(text("tie"), "pairs", String.join("، ", ties)));
        }
        JSONObject flags = out.optJSONObject("flags");
        boolean validity = flags != null && flags.optBoolean("responseValidity");
        if (validity) {
            overview = text("validity") + "\n\n" + overview;
            notes.put(text("validity"));
        }
        String presetId = entry.getJSONArray("presets").getString(Math.min(selected, entry.getJSONArray("presets").length() - 1));
        if (tied > 1) leadingGoal = null;
        if (validity) presetId = "validity";
        JSONObject preset = catalog.getJSONObject("presets").getJSONObject(presetId);
        JSONArray steps = new JSONArray().put(preset.getString("step")).put(preset.getString("support"));
        String goal = leadingGoal == null ? preset.getJSONArray("goals").getString(0) : leadingGoal;
        steps.put(catalog.getJSONObject("goals").getJSONObject(goal).getJSONArray("map").getJSONObject(1).getString("text"));
        for (int i = 0; i < steps.length(); i++) notes.put(steps.get(i));
        notes.put(text("limitation"));
        JSONArray recommendations = recommendations(code, out, dimensions, preset, selected, validity);
        for (int i = 0; i < recommendations.length(); i++) {
            JSONObject resource = recommendations.getJSONObject(i);
            notes.put(resource.getString("title") + ": " + resource.getString("reason") + " " + resource.optString("action"));
        }
        String summary = overview;
        if (insights.length() > 0 && !code.endsWith("Raven")) {
            for (int i = 0; i < insights.length(); i++)
                overview += "\n\n" + insights.getJSONObject(i).getString("text");
        }
        JSONObject report = new JSONObject().put("title", entry.getString("title")).put("overview", summary)
                .put("dimensionInsights", insights).put("nextSteps", steps).put("reflection", text("reflection"))
                .put("limitations", text("limitation")).put("recommendations", recommendations);
        return out.put("interpretation", overview).put("notes", notes).put("report", report).put("interpretationVersion", catalog.getString("version"));
    }
}
