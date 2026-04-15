package irysc.gachesefid.Models;

public enum CommentSection {
    TEACH, CONTENT, ADVISOR, VIDEO;

    public String getName() {
        return name().toLowerCase();
    }
}
