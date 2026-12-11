package irysc.gachesefid.Models;

public enum CommentSection {
    TEACH, CONTENT, ADVISOR, VIDEO, PSYCHOLOGY;

    public String getName() {
        return name().toLowerCase();
    }
}
