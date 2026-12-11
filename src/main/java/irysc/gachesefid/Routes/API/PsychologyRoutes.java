package irysc.gachesefid.Routes.API;

import static irysc.gachesefid.Utility.Utility.generateSuccessMsg;

import irysc.gachesefid.Dto.psychology.PsychologyAnswersRequest;
import irysc.gachesefid.Dto.psychology.PsychologyCheckoutRequest;
import irysc.gachesefid.Dto.psychology.PsychologyRatingRequest;
import irysc.gachesefid.Routes.Router;
import irysc.gachesefid.Service.psychology.PsychologyCheckout;
import irysc.gachesefid.Service.psychology.PsychologyService;
import irysc.gachesefid.Validator.ObjectIdConstraint;
import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/psychology")
@Validated
public class PsychologyRoutes extends Router {

    private final PsychologyService psychologyService;
    private final PsychologyCheckout psychologyCheckout;

    @GetMapping("/public/exams")
    public String list() {
        return generateSuccessMsg(psychologyService.list(false));
    }

    @GetMapping("/public/exams/{slug}")
    public String detail(@PathVariable String slug) {
        return generateSuccessMsg(psychologyService.publicExam(slug));
    }

    @GetMapping("/exams/{code}/feedback")
    public String feedback(HttpServletRequest request, @PathVariable String code) throws Exception {
        return generateSuccessMsg(psychologyService.mine(code, getUserId(request)));
    }

    @PutMapping("/exams/{code}/rate")
    public String rate(
        HttpServletRequest request,
        @PathVariable String code,
        @RequestBody @Valid PsychologyRatingRequest body
    ) throws Exception {
        return generateSuccessMsg(psychologyService.rate(code, getUserId(request), body.getRate()));
    }

    @PostMapping("/exams/{code}/checkout")
    public String checkout(
        HttpServletRequest request,
        @PathVariable String code,
        @RequestBody @Valid PsychologyCheckoutRequest body
    ) throws Exception {
        return psychologyCheckout.buy(code, getUserId(request), body.toJson());
    }

    @GetMapping("/attempts/{id}")
    public String attempt(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId id
    ) throws Exception {
        return generateSuccessMsg(psychologyService.attempt(id, getUserId(request)));
    }

    @PutMapping("/attempts/{id}/answers")
    public String answers(
        HttpServletRequest request,
        @PathVariable @ObjectIdConstraint ObjectId id,
        @RequestBody @Valid PsychologyAnswersRequest body
    ) throws Exception {
        return generateSuccessMsg(
            psychologyService.saveAnswers(id, getUserId(request), body.toJson().getJSONObject("answers"), false)
        );
    }

    @PostMapping("/attempts/{id}/complete")
    public String complete(
        HttpServletRequest request,
        @PathVariable @ObjectIdConstraint ObjectId id,
        @RequestBody @Valid PsychologyAnswersRequest body
    ) throws Exception {
        return generateSuccessMsg(
            psychologyService.saveAnswers(id, getUserId(request), body.toJson().getJSONObject("answers"), true)
        );
    }

    @GetMapping("/mine")
    public String mine(HttpServletRequest request) throws Exception {
        return generateSuccessMsg(psychologyService.mine(getUserId(request)));
    }

    @GetMapping("/results")
    public String results(HttpServletRequest request) throws Exception {
        return generateSuccessMsg(psychologyService.completedResults(getUserId(request)));
    }

    @GetMapping("/results/{id}")
    public String result(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId id
    ) throws Exception {
        return generateSuccessMsg(psychologyService.result(id, getUserId(request)));
    }

    @GetMapping("/attempts/{id}/questions/{questionId}/image")
    public ResponseEntity<byte[]> questionImage(
        HttpServletRequest request,
        @PathVariable @ObjectIdConstraint ObjectId id,
        @PathVariable String questionId
    ) throws Exception {
        return psychologyService.ownedQuestionImage(id, getUserId(request), questionId);
    }

    @GetMapping("/public/media/{code}/{kind}")
    public ResponseEntity<byte[]> media(@PathVariable String code, @PathVariable String kind) {
        return psychologyService.publicMedia(code, kind);
    }
}
