package irysc.gachesefid.Models;

import java.util.Optional;

public enum PsychologyExam {
    BECK_DEPRESSION("beckDepression"),
    BECK_ANXIETY("beckAnxiety"),
    CDI("CDI"),
    RCMAS("RCMAS"),
    CANNOR("cannor"),
    CATTELL("cattell"),
    GARDNER("gardner"),
    GHQ("GHQ"),
    HERMANS("hermans"),
    LASSI("LASSI"),
    MBTI("MBTI"),
    CUSTOM("custom"),
    HOLLAND("haland"),
    EYSENCK("izenk"),
    NEO("neo"),
    STANDARD_RAVEN("standardRaven"),
    CHILD_RAVEN("childRaven"),
    ADVANCED_RAVEN("proRaven");

    private final String code;

    PsychologyExam(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public static Optional<PsychologyExam> fromCode(String code) {
        for (PsychologyExam exam : values()) if (exam.getCode().equalsIgnoreCase(code)) return Optional.of(exam);
        return Optional.empty();
    }
}
