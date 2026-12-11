package irysc.gachesefid.Models;

public enum TicketSection {

    QUIZ, CLASS, UPGRADELEVEL, REQUESTMOENY, ACCESS, ADVISOR, PSYCHOLOGY;

    public String getName() {
        return name().toLowerCase();
    }
}
