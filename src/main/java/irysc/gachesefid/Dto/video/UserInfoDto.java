package irysc.gachesefid.Dto.video;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class UserInfoDto {
    private List<String> jobs;
    private Integer studentsCount;
    private Integer packagesCount;
    private Integer age;
    private String bio;
    private String pic;
}
