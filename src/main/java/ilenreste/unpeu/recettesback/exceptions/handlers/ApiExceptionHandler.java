package ilenreste.unpeu.recettesback.exceptions.handlers;

import ilenreste.unpeu.recettesback.entities.recipes.RecipeListEntity;
import ilenreste.unpeu.recettesback.exceptions.AccountPendingApprovalException;
import ilenreste.unpeu.recettesback.exceptions.AdminRoleConflict;
import ilenreste.unpeu.recettesback.exceptions.AdminRoleConflictException;
import ilenreste.unpeu.recettesback.exceptions.CommonPasswordException;
import ilenreste.unpeu.recettesback.exceptions.ForbiddenOperationException;
import ilenreste.unpeu.recettesback.exceptions.InvalidInputException;
import ilenreste.unpeu.recettesback.exceptions.InvalidReferenceException;
import ilenreste.unpeu.recettesback.exceptions.LastAdministratorException;
import ilenreste.unpeu.recettesback.exceptions.RateLimitExceededException;
import ilenreste.unpeu.recettesback.exceptions.RecipeListConflict;
import ilenreste.unpeu.recettesback.exceptions.RecipeListConflictException;
import ilenreste.unpeu.recettesback.exceptions.ResourceConflictException;
import ilenreste.unpeu.recettesback.exceptions.ResourceNotFoundException;
import ilenreste.unpeu.recettesback.exceptions.RetryableException;
import ilenreste.unpeu.recettesback.exceptions.ServiceOverloadedException;
import ilenreste.unpeu.recettesback.exceptions.StorageQuotaExceededException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorLoginException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorProblem;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.log4j.Log4j2;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.util.DisconnectedClientHelper;

import java.io.UncheckedIOException;
import java.net.URI;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * The single place that turns an exception type into an HTTP status, so that
 * controllers hold no {@code try/catch} at all.
 * <p>
 * Ordered {@link Ordered#LOWEST_PRECEDENCE} on purpose. Spring resolves an
 * exception by walking {@code @ControllerAdvice} beans in {@code @Order}
 * sequence and taking the <em>first</em> one with a matching handler method —
 * specificity of the exception type only breaks ties within a single class. A
 * targeted advice must therefore be {@link Ordered#HIGHEST_PRECEDENCE}, or it
 * becomes dead code that no status-only test would ever notice. See
 * {@code docs/api-error-handling.md}.
 * <p>
 * Extending {@link ResponseEntityExceptionHandler} means Spring's own
 * exceptions (bean-validation failures, unreadable bodies, unsupported methods)
 * come back in the same RFC 9457 {@code ProblemDetail} shape.
 * <p>
 * It sits in {@code exceptions.handlers} with the other advice and
 * {@link ProblemDetailErrorResponder}: the three classes that <em>answer</em>
 * failures, kept apart from the exception types that <em>describe</em> them, and
 * kept together because which advice wins is decided by the {@code @Order} on
 * each — a relationship that is invisible when they sit in different packages.
 */
@Log4j2
@Order(Ordered.LOWEST_PRECEDENCE)
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    /**
     * Every {@code detail} reaches a caller who may be anonymous — every GET in
     * this API is public — so an unexpected failure says nothing about itself.
     * The stack trace goes to the log, never to the response.
     */
    static final String GENERIC_500_DETAIL = "The request could not be processed.";

    /** PostgreSQL SQLState for a unique-constraint violation. */
    private static final String UNIQUE_VIOLATION_SQL_STATE = "23505";

    @ExceptionHandler(ResourceNotFoundException.class)
    ResponseEntity<ProblemDetail> handleNotFound(ResourceNotFoundException exception) {
        log.debug("Resource not found: {}", exception.getMessage());
        return problem(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    /**
     * Covers {@link InvalidReferenceException} too, since it is a subclass — one
     * handler rather than two identical ones.
     */
    @ExceptionHandler(InvalidInputException.class)
    ResponseEntity<ProblemDetail> handleInvalidInput(InvalidInputException exception) {
        log.debug("Rejecting an unusable request payload: {}", exception.getMessage());
        return problem(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    /**
     * An oversized multipart part is rejected by the servlet container before any
     * application code runs. {@link ResponseEntityExceptionHandler} already maps
     * it to 413, so this <strong>overrides its hook</strong> rather than
     * declaring another {@code @ExceptionHandler} for the same type — two
     * handlers for one exception is an ambiguity Spring refuses to start with.
     * All this adds is a detail naming the limit, so the caller knows how much
     * smaller the file has to be.
     */
    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException exception, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        log.info("Rejecting an upload above the multipart size limit");
        long maxBytes = exception.getMaxUploadSize();
        String detail = maxBytes > 0
                ? "That file is too large. The maximum upload size is %d MB.".formatted(maxBytes / (1024 * 1024))
                : "That file is too large.";
        return handleExceptionInternal(exception, ProblemDetail.forStatusAndDetail(status, detail),
                headers, status, request);
    }

    /**
     * A file sent the wrong way: the request is not {@code multipart/form-data}, so Spring has no part to give the
     * controller — a 415, and not the 500 it fell to when nothing mapped it.
     * <p>
     * A {@link MultipartException} on a request that <em>is</em> multipart is a body that could not be parsed or a
     * temporary file that could not be written, which can be the server's own failure (a full disk, an antivirus
     * quarantining the spooled part), so it stays the unexpected failure it was, with one exception: <strong>the
     * client hanging up</strong> before it had sent the whole body, which is what closing the upload form does. That
     * is not a failure of the server and is not logged as one (no {@code error}, no stack trace): the request is
     * simply incomplete, a {@code 400} nobody will read. It is recognised by the framework's own
     * {@link DisconnectedClientHelper}, which looks through the cause chain for the container's abort exceptions and
     * for a reset or broken connection, whatever the container. Its subclass {@link MaxUploadSizeExceededException} keeps the
     * 413 of the hook above: the handler whose declared type is closest wins.
     */
    @ExceptionHandler(MultipartException.class)
    ResponseEntity<ProblemDetail> handleMultipart(MultipartException exception, HttpServletRequest request) {
        if (!StringUtils.startsWithIgnoreCase(request.getContentType(), "multipart/")) {
            log.debug("Rejecting a file upload that is not multipart/form-data: {}", exception.getMessage());
            return problem(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "The file must be sent as multipart/form-data, in a part named 'file'.");
        }
        if (DisconnectedClientHelper.isClientDisconnectedException(exception)) {
            log.info("The client hung up before it had sent the whole body of {} {}",
                    request.getMethod(), request.getRequestURI());
            return problem(HttpStatus.BAD_REQUEST, "The upload was interrupted before it was complete.");
        }
        return handleUnexpected(exception, request);
    }

    /**
     * A query string Tomcat cannot parse, such as a parameter with no name ({@code ?&=}): Tomcat 11 throws on the
     * first read of the parameters instead of skipping the chunk, which reached {@link #handleUnexpected} as a 500
     * with a stack trace (security audit SEC-015, found by ZAP). It is the request that is malformed, so 400, with
     * a fixed detail: the exception's message quotes the client's bytes, which have no business in the answer or,
     * unescaped, in the log.
     */
    @ExceptionHandler(InvalidParameterException.class)
    ResponseEntity<ProblemDetail> handleInvalidParameters(InvalidParameterException exception,
                                                          HttpServletRequest request) {
        log.info("Rejecting {} {}: the query string or form body could not be parsed", request.getMethod(),
                request.getRequestURI());
        return problem(HttpStatus.BAD_REQUEST, "The query string could not be parsed.");
    }

    /**
     * Momentary capacity, not failure — so 503 with {@code Retry-After}, never a
     * 500. Nothing is wrong with the request and repeating it shortly will work.
     */
    @ExceptionHandler(ServiceOverloadedException.class)
    ResponseEntity<ProblemDetail> handleOverloaded(ServiceOverloadedException exception) {
        log.warn("Refusing a request at capacity: {}", exception.getMessage());
        return retryable(HttpStatus.SERVICE_UNAVAILABLE, exception);
    }

    /**
     * The caller's own allowance, not the server's capacity — so 429, with the
     * same {@code Retry-After} contract so a client has one thing to read whether
     * it was throttled or queued.
     */
    @ExceptionHandler(RateLimitExceededException.class)
    ResponseEntity<ProblemDetail> handleRateLimited(RateLimitExceededException exception) {
        log.warn("Refusing a request over its rate limit: {}", exception.getMessage());
        return retryable(HttpStatus.TOO_MANY_REQUESTS, exception);
    }

    @ExceptionHandler(ResourceConflictException.class)
    ResponseEntity<ProblemDetail> handleConflict(ResourceConflictException exception) {
        log.info("Request conflicts with existing state: {}", exception.getMessage());
        return problem(HttpStatus.CONFLICT, exception.getMessage());
    }

    /**
     * A conflict a client has to recognise without reading its message, so it carries a {@code type} and a
     * {@code title} of its own. More specific than {@link #handleConflict} in the same class, so Spring picks
     * it for the subclass without any {@code @Order} question. See {@link RecipeListConflict}.
     */
    @ExceptionHandler(RecipeListConflictException.class)
    ResponseEntity<ProblemDetail> handleRecipeListConflict(RecipeListConflictException exception) {
        log.info("Recipe list rule refused the request ({}): {}", exception.conflict(), exception.getMessage());
        return problem(exception.conflict().type(), exception.conflict().title(), exception.getMessage());
    }

    /** The member's pictures fill their quota: a 409 with a {@code type} of its own, like the recipe list ones. */
    @ExceptionHandler(StorageQuotaExceededException.class)
    ResponseEntity<ProblemDetail> handleStorageQuota(StorageQuotaExceededException exception) {
        log.info("Storage quota refused an upload: {}", exception.getMessage());
        return problem(StorageQuotaExceededException.TYPE, StorageQuotaExceededException.TITLE, exception.getMessage());
    }

    /** A new password on the list of common ones: a 400 with a {@code type} of its own (docs/password-policy.md). */
    @ExceptionHandler(CommonPasswordException.class)
    ResponseEntity<ProblemDetail> handleCommonPassword(CommonPasswordException exception) {
        return problem(HttpStatus.BAD_REQUEST, CommonPasswordException.TYPE, CommonPasswordException.TITLE,
                exception.getMessage());
    }

    /** The right password for an account that waits for approval: a 403 with a {@code type} of its own. */
    @ExceptionHandler(AccountPendingApprovalException.class)
    ResponseEntity<ProblemDetail> handlePendingApproval(AccountPendingApprovalException exception) {
        return problem(HttpStatus.FORBIDDEN, AccountPendingApprovalException.TYPE, AccountPendingApprovalException.TITLE,
                exception.getMessage());
    }

    /** The last administrator deleting their own account: a 409 with a {@code type} of its own. */
    @ExceptionHandler(LastAdministratorException.class)
    ResponseEntity<ProblemDetail> handleLastAdministrator(LastAdministratorException exception) {
        return problem(HttpStatus.CONFLICT, LastAdministratorException.TYPE, LastAdministratorException.TITLE,
                exception.getMessage());
    }

    /** An administrator's rights that cannot change: see {@link AdminRoleConflict} for each case. */
    @ExceptionHandler(AdminRoleConflictException.class)
    ResponseEntity<ProblemDetail> handleAdminRoleConflict(AdminRoleConflictException exception) {
        AdminRoleConflict conflict = exception.getConflict();
        log.info("Administrator's rights left unchanged: {}", conflict);
        return problem(conflict.getType(), conflict.getTitle(), conflict.getDetail());
    }

    /** The second factor refuses: see {@link TwoFactorProblem} for each case and its status. */
    @ExceptionHandler(TwoFactorException.class)
    ResponseEntity<ProblemDetail> handleTwoFactor(TwoFactorException exception) {
        TwoFactorProblem problem = exception.getProblem();
        log.info("Second factor: {}", problem);
        ResponseEntity<ProblemDetail> answer =
                problem(problem.getStatus(), problem.getType(), problem.getTitle(), problem.getDetail());
        if (exception instanceof TwoFactorLoginException login && answer.getBody() != null) {
            answer.getBody().setProperty("twoFactorToken", login.getTwoFactorToken());
        }
        return answer;
    }

    @ExceptionHandler(ForbiddenOperationException.class)
    ResponseEntity<ProblemDetail> handleForbidden(ForbiddenOperationException exception) {
        log.warn("Operation refused: {}", exception.getMessage());
        return problem(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    /**
     * Only a <em>unique</em> violation is a conflict.
     * <p>
     * {@link DataIntegrityViolationException} is Spring's wrapper for every
     * constraint class — NOT NULL, foreign key, check — and most of those mean
     * an application bug. Mapping the whole type to 409 would both tell the
     * caller to resolve a conflict that does not exist and hide the real bug,
     * since 409 is the branch that does not log a stack trace. The narrowing
     * tests the SQLState rather than the message text: constraint messages are
     * Postgres-version specific and locale-dependent.
     * <p>
     * One constraint is recognised <em>by name</em>: the recipe list name. A request that passes the service's
     * pre-check and then loses the insert to a concurrent one must get the same typed conflict the pre-check
     * gives, not an untyped one on the one route where the client already knows what the conflict is.
     * <p>
     * See {@link #mentions} for why the name is looked for in the message rather than read from Hibernate.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ProblemDetail> handleDataIntegrityViolation(DataIntegrityViolationException exception) {
        if (isUniqueViolation(exception)) {
            // "lost a race" and not "lost a create race": the services now pre-check uniqueness on
            // update as well as create, so whichever write reaches here did so by losing to a
            // concurrent one. The old wording sent an operator looking at registrations for a
            // conflict raised by PUT /users/update.
            log.info("A unique constraint lost a race", exception);
            return mentions(exception, RecipeListEntity.UNIQUE_NAME_CONSTRAINT)
                    ? handleRecipeListConflict(RecipeListConflictException.nameTaken())
                    : problem(HttpStatus.CONFLICT, "That value already exists.");
        }
        log.error("Unexpected data integrity violation", exception);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, GENERIC_500_DETAIL);
    }

    /**
     * Hands Spring Security's own exceptions back rather than answering them.
     * <p>
     * Without this, {@code @ExceptionHandler(Exception.class)} below swallows them: it runs at the
     * {@code DispatcherServlet} level, which is <em>inside</em> {@code ExceptionTranslationFilter},
     * so an {@link AuthenticationException} thrown by {@code AuthenticationManager} during
     * {@code POST /auth/login} would never reach the filter that turns it into a 401 — and a wrong
     * password would answer <strong>500</strong>. Same for an {@link AccessDeniedException} raised
     * below the dispatcher.
     * <p>
     * Rethrowing is the supported idiom: {@code ExceptionHandlerExceptionResolver} treats a handler
     * that throws the original exception as "not resolved" and lets it continue up the chain to
     * {@code ExceptionTranslationFilter}, which invokes
     * {@link ProblemDetailErrorResponder}.
     */
    @ExceptionHandler({AuthenticationException.class, AccessDeniedException.class})
    ResponseEntity<ProblemDetail> rethrowSecurityException(RuntimeException exception) {
        throw exception;
    }

    /**
     * Storage that could not be read or written: a full disk, a media root that
     * turned unwritable, an upload the container could not stream to the end.
     * <p>
     * Still a 500, because it is the server that failed and not the request, but
     * handled explicitly so the log says which kind of failure it was instead of
     * filing it under {@link #handleUnexpected} with the programming bugs. Note
     * this is no longer where an undecodable image lands: {@code ImageReencoder}
     * raises {@link InvalidInputException} for that, which is a 400.
     */
    @ExceptionHandler(UncheckedIOException.class)
    ResponseEntity<ProblemDetail> handleStorageFailure(UncheckedIOException exception) {
        log.error("Storage or stream failure while serving a request", exception);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, GENERIC_500_DETAIL);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception exception, HttpServletRequest request) {
        log.error("Unhandled exception while serving {} {}",
                request.getMethod(), request.getRequestURI(), exception);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, GENERIC_500_DETAIL);
    }

    /**
     * Walks the cause chain rather than inspecting only the immediate cause:
     * how deeply Hibernate and Spring nest the driver's {@link SQLException}
     * is an implementation detail of versions we do not control.
     */
    private boolean isUniqueViolation(Throwable throwable) {
        return causeChain(throwable).anyMatch(cause -> cause instanceof SQLException sqlException
                && UNIQUE_VIOLATION_SQL_STATE.equals(sqlException.getSQLState()));
    }

    /**
     * Whether a message anywhere in the chain names this constraint.
     * <p>
     * Looked for in the message, <strong>not</strong> read from Hibernate's
     * {@code ConstraintViolationException.getConstraintName()}. Hibernate extracts that name by matching the English
     * wording of the server's message ({@code violates unique constraint "x"}), so against a server whose messages
     * are localised ({@code rompt la contrainte unique « x »}, as the development PostgreSQL's are, on some
     * connections) it finds nothing, and the typed conflict silently degrades to the untyped one — a failure that
     * only shows on the machine whose language differs. The identifier is the one part of the message that is the
     * same in every language, and the SQLState that selects this branch ({@code 23505}) is not worded at all.
     * <p>
     * Only the FIRST line of a message is read. The server puts the violated constraint there, and puts a
     * {@code Detail: Key (column)=(value) already exists.} line after it, whose value is whatever the caller typed: a
     * username or an ingredient called exactly like this constraint must not be taken for a collision on it.
     */
    private boolean mentions(Throwable throwable, String constraintName) {
        return causeChain(throwable)
                .map(Throwable::getMessage)
                .filter(Objects::nonNull)
                .map(message -> message.lines().findFirst().orElse(""))
                .anyMatch(firstLine -> firstLine.contains(constraintName));
    }

    /**
     * The throwable and its causes, outermost first. Guarded against a cause that is its own cause, which
     * some drivers produce and which would otherwise never end.
     */
    private Stream<Throwable> causeChain(Throwable throwable) {
        List<Throwable> chain = new ArrayList<>();
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            chain.add(cause);
            if (cause.getCause() == cause) {
                break;
            }
        }
        return chain.stream();
    }

    /**
     * A problem response that also tells the caller when to come back.
     * <p>
     * {@code Retry-After} is whole seconds, rounded <em>up</em> and never below one:
     * see {@link RetryableException#wholeSeconds}. A client that obeys the header
     * must not come back early to be refused again, and must never read {@code 0}
     * as "immediately".
     */
    private ResponseEntity<ProblemDetail> retryable(HttpStatusCode status, RetryableException exception) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(exception.retryAfterSeconds()))
                .body(ProblemDetail.forStatusAndDetail(status, exception.getMessage()));
    }

    /**
     * No {@code setInstance} here, and therefore no {@code HttpServletRequest}
     * parameter on the handlers above.
     * <p>
     * Spring MVC fills a returned {@code ProblemDetail} instance field from the
     * request URI when it is null, in {@code HttpEntityMethodProcessor}, so
     * setting it by hand was a line that changed nothing while forcing eight
     * handlers to accept an argument they never otherwise read.
     * {@link #handleMaxUploadSizeExceededException} is the proof: it has never
     * set it and has always answered with a populated instance field.
     * <p>
     * {@code ProblemDetailErrorResponder} is the one place that still must set it
     * itself, because it writes through an {@code ObjectMapper} from inside the
     * filter chain, above the {@code DispatcherServlet}, where no return-value
     * handler runs.
     */
    private ResponseEntity<ProblemDetail> problem(HttpStatusCode status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }

    /** A 409 whose {@code type} and {@code title} say which conflict it is, for a client to switch on. */
    private ResponseEntity<ProblemDetail> problem(URI type, String title, String detail) {
        return problem(HttpStatus.CONFLICT, type, title, detail);
    }

    /** A problem whose {@code type} and {@code title} say which failure it is, for a client to switch on. */
    private ResponseEntity<ProblemDetail> problem(HttpStatus status, URI type, String title, String detail) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
        body.setType(type);
        body.setTitle(title);
        return ResponseEntity.status(status).body(body);
    }
}
