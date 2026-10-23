package irysc.gachesefid.entity.video;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import irysc.gachesefid.Dto.Serializer.LongDateSerialization;
import irysc.gachesefid.Dto.Serializer.ObjectIdSerializer;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.bson.types.ObjectId;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class VideoEntity {
    @JsonSerialize(using = ObjectIdSerializer.class)
    private ObjectId id;
    private String title;
    private String slug;
    private List<String> author;
    private String caption;
    private List<String> tags;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer priority;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String link;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean visibility;
    private Integer duration;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean special;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonSerialize(using = LongDateSerialization.class)
    private Long createdAt;
    // transient
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String createdAgo;
    @JsonIgnore
    private Integer rate;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer likes;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer disLikes;
    private Integer seen;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer distinctSeen;
    private String pic;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonSerialize(using = ObjectIdSerializer.class)
    private ObjectId createdBy;
    // transient
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean isBookmark;
    // transient
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean likeOrDislike;
}
