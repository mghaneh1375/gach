package irysc.gachesefid.Controllers.RestController.quiz;

import static irysc.gachesefid.Utility.StaticValues.JUST_TITLE;
import static irysc.gachesefid.Main.GachesefidApplication.iryscQuizRepository;
import static irysc.gachesefid.Main.GachesefidApplication.openQuizRepository;
import java.util.stream.Collectors;
import irysc.gachesefid.Dto.QuizDigestDto;
import irysc.gachesefid.Dto.ResponseDto;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Routes.Router;
import irysc.gachesefid.Validator.EnumValidator;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.validation.constraints.NotBlank;
import java.util.List;

@RestController
@Validated
@RequestMapping(value = "/admin/quiz")
public class AdminQuizController extends Router {

    @GetMapping("/digests")
    @ResponseBody
    public ResponseEntity<ResponseDto<List<QuizDigestDto>>> digests(
            @RequestParam(name = "mode") @NotBlank @EnumValidator(enumClazz = AllKindQuiz.class) String mode
    ) {
        List<QuizDigestDto> digestDtos = null;
        if(mode.equalsIgnoreCase(AllKindQuiz.OPEN.getName()))
            digestDtos = openQuizRepository.metadata(null, JUST_TITLE, null, 0, 0).stream().map(QuizDigestDto::fromExam).collect(Collectors.toList());
        else if(mode.equalsIgnoreCase(AllKindQuiz.IRYSC.getName()))
            digestDtos = iryscQuizRepository.metadata(null, JUST_TITLE, null, 0, 0).stream().map(QuizDigestDto::fromExam).collect(Collectors.toList());

        return new ResponseEntity<>(
                ResponseDto
                        .listBuilder(QuizDigestDto.class)
                        .data(digestDtos)
                        .status("ok")
                        .build(),
                HttpStatus.OK
        );
    }

}
