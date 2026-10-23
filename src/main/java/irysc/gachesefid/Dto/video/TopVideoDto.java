package irysc.gachesefid.Dto.video;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import irysc.gachesefid.Dto.Serializer.LongDateSerialization;
import irysc.gachesefid.Dto.Serializer.ObjectIdSerializer;
import lombok.Data;
import org.bson.types.ObjectId;

import java.util.List;

@Data
public class TopVideoDto {
    @JsonSerialize(using = ObjectIdSerializer.class)
    private ObjectId id;
    private Long seen;
    private Long rate;
    private String title;
    private String slug;
    private String pic;
    private List<String> author;
    private List<String> tags;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonSerialize(using = LongDateSerialization.class)
    private Long createdAt;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer likes;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer disLikes;
}