package by.parakhnevich.gateway.controller.auth;

import by.parakhnevich.common.dto.response.user.UserResponse;
import by.parakhnevich.gateway.domain.dto.request.user.LoginRequestDto;
import by.parakhnevich.gateway.domain.dto.request.user.SignUpRequestDto;
import by.parakhnevich.gateway.domain.dto.response.user.AuthResponseDto;
import by.parakhnevich.gateway.domain.dto.response.user.SignUpResponseDto;
import by.parakhnevich.gateway.kafka.producer.UserRequestProducer;
import by.parakhnevich.gateway.util.mapper.UserMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

/**
 * Created by agallochum on 2026-05-12
 */
@Tag(name = "Auth", description = "Registration and authentication operations")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger LOGGER = LoggerFactory.getLogger(AuthController.class);

    private final UserRequestProducer userRequestProducer;
    private final UserMapper userMapper;

    @Value("${kafka.timeout:6}")
    private long brokerTimeout;

    public AuthController(UserRequestProducer userRequestProducer, UserMapper userMapper) {
        this.userRequestProducer = userRequestProducer;
        this.userMapper = userMapper;
    }

    @Operation(
            summary = "Register user",
            description = "Creates a new user account. On success returns the registered user "
                    + "along with a JWT access token so the client is immediately logged in."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "User registered",
                    content = @Content(schema = @Schema(implementation = SignUpResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Invalid request payload", content = @Content),
            @ApiResponse(responseCode = "409", description = "Username or email already exists", content = @Content),
            @ApiResponse(responseCode = "504", description = "user-service did not respond within timeout", content = @Content),
            @ApiResponse(responseCode = "500", description = "Internal error", content = @Content)
    })
    @PostMapping("/register")
    public ResponseEntity<SignUpResponseDto> register(@RequestBody SignUpRequestDto request) {
        return send("register",
                () -> userRequestProducer.register(
                        request.getEmail(), request.getUsername(), request.getPassword()),
                userMapper::toSignUpResponse);
    }

    @Operation(
            summary = "Authenticate user",
            description = "Verifies credentials and issues a JWT access token. "
                    + "The token is also persisted server-side (last login timestamp is updated)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Authenticated",
                    content = @Content(schema = @Schema(implementation = AuthResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Bad credentials or unknown user", content = @Content),
            @ApiResponse(responseCode = "504", description = "user-service did not respond", content = @Content),
            @ApiResponse(responseCode = "500", description = "Internal error", content = @Content)
    })
    @PostMapping("/login")
    public ResponseEntity<AuthResponseDto> login(@RequestBody LoginRequestDto request) {
        return send("login",
                () -> userRequestProducer.authenticate(request.getUsername(), request.getPassword()),
                userMapper::toAuthResponse);
    }

    private <R> ResponseEntity<R> send(String operation,
                                       Callable<CompletableFuture<UserResponse>> action,
                                       Function<UserResponse.Single, R> mapper) {
        try {
            var response = action.call().get(brokerTimeout, TimeUnit.SECONDS);
            if (response instanceof UserResponse.Single single && single.isSuccess()) {
                return ResponseEntity.ok(mapper.apply(single));
            }
            return ResponseEntity.status(response.responseCode().getCode()).build();
        } catch (TimeoutException e) {
            LOGGER.error("Timeout for {}", operation, e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        } catch (Exception e) {
            LOGGER.error("Error for {}", operation, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }
}