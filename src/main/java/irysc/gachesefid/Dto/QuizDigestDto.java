package irysc.gachesefid.Dto;

import irysc.gachesefid.entity.quiz.separated.ExamMetadataView;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import irysc.gachesefid.Dto.Serializer.LongDateSerialization;
import irysc.gachesefid.Dto.Serializer.ObjectIdSerializer;
import lombok.Builder;
import lombok.Data;
import org.bson.types.ObjectId;

import java.util.List;

@Data
@Builder
public class QuizDigestDto {
    @JsonSerialize(using = ObjectIdSerializer.class)
    private ObjectId id;
    private String title;
    @JsonSerialize(using = LongDateSerialization.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Long startRegistry;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonSerialize(using = LongDateSerialization.class)
    private Long endRegistry;
    @JsonSerialize(using = LongDateSerialization.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Long start;
    @JsonSerialize(using = LongDateSerialization.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Long end;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<String> tags;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String mode;

    public static QuizDigestDto fromExam(ExamMetadataView exam) {
        return QuizDigestDto
                .builder()
                .id((ObjectId) exam.getId())
                .title(exam.getTitle())
                .mode(exam.getMode() == null ? null : exam.getMode().getName())
                .tags(exam.getTags())
                .startRegistry(exam.getStartRegistry())
                .endRegistry(exam.getEndRegistry())
                .start(exam.getStart())
                .end(exam.getEnd())
                .build();
    }
}
