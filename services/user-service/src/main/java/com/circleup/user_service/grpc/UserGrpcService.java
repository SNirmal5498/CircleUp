package com.circleup.user_service.grpc;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.circleup.grpc.user.v1.BatchUsersRequest;
import com.circleup.grpc.user.v1.BatchUsersResponse;
import com.circleup.grpc.user.v1.SyncUserProfileRequest;
import com.circleup.grpc.user.v1.SyncUserProfileResponse;
import com.circleup.grpc.user.v1.UserExistsRequest;
import com.circleup.grpc.user.v1.UserExistsResponse;
import com.circleup.grpc.user.v1.UserServiceGrpc;
import com.circleup.grpc.user.v1.UserSummary;
import com.circleup.user_service.dto.UserCreateRequestDTO;
import com.circleup.user_service.dto.UserSearchResultDTO;
import com.circleup.user_service.exception.EmailAlreadyInUseException;
import com.circleup.user_service.exception.UserAlreadyExistsException;
import com.circleup.user_service.repository.UserRepository;
import com.circleup.user_service.service.UserService;

import io.grpc.Status;
import io.grpc.stub.StreamObserver;

/**
 * gRPC endpoint exposing internal user directory lookups and idempotent post-registration
 * profile synchronization to mutually authenticated CircleUp services.
 */
@Service
public class UserGrpcService extends UserServiceGrpc.UserServiceImplBase {

    private final UserRepository userRepository;
    private final UserService userService;

    public UserGrpcService(UserRepository userRepository, UserService userService) {
        this.userRepository = userRepository;
        this.userService = userService;
    }

    @Override
    public void checkUserExists(
            UserExistsRequest request,
            StreamObserver<UserExistsResponse> responseObserver) {
        String canonicalUserId = parseCanonicalUuid(request != null ? request.getUserId() : null, "user_id", responseObserver);
        if (canonicalUserId == null) {
            return;
        }
        boolean exists = userRepository.existsById(canonicalUserId);
        responseObserver.onNext(UserExistsResponse.newBuilder().setExists(exists).build());
        responseObserver.onCompleted();
    }

    @Override
    public void getUsersByIds(
            BatchUsersRequest request,
            StreamObserver<BatchUsersResponse> responseObserver) {
        if (request == null || request.getUserIdsList().isEmpty()) {
            responseObserver.onNext(BatchUsersResponse.getDefaultInstance());
            responseObserver.onCompleted();
            return;
        }
        try {
            List<UserSearchResultDTO> found = userService.getUsersByIds(request.getUserIdsList());
            BatchUsersResponse.Builder builder = BatchUsersResponse.newBuilder();
            for (UserSearchResultDTO user : found) {
                UserSummary.Builder item = UserSummary.newBuilder()
                        .setUserId(user.userId() != null ? user.userId() : "")
                        .setFullName(user.fullName() != null ? user.fullName() : "");
                if (user.profileImage() != null) {
                    item.setProfileImage(user.profileImage());
                }
                builder.addUsers(item.build());
            }
            responseObserver.onNext(builder.build());
            responseObserver.onCompleted();
        } catch (IllegalArgumentException ex) {
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(ex.getMessage()).asRuntimeException());
        }
    }

    @Override
    public void syncUserProfile(
            SyncUserProfileRequest request,
            StreamObserver<SyncUserProfileResponse> responseObserver) {
        String canonicalUserId = parseCanonicalUuid(request != null ? request.getUserId() : null, "user_id", responseObserver);
        if (canonicalUserId == null) {
            return;
        }
        String fullName = request.getFullName() != null ? request.getFullName().trim() : "";
        String email = request.getEmail() != null ? request.getEmail().trim() : "";
        if (fullName.isEmpty() || email.isEmpty()) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("full_name and email must not be blank.")
                    .asRuntimeException());
            return;
        }
        try {
            userService.createUser(canonicalUserId, new UserCreateRequestDTO(fullName, email, null, null));
            responseObserver.onNext(SyncUserProfileResponse.newBuilder()
                    .setCreated(true)
                    .setMessage("User profile created.")
                    .build());
            responseObserver.onCompleted();
        } catch (UserAlreadyExistsException | EmailAlreadyInUseException ex) {
            responseObserver.onNext(SyncUserProfileResponse.newBuilder()
                    .setCreated(false)
                    .setMessage("User profile already exists.")
                    .build());
            responseObserver.onCompleted();
        }
    }

    private static <T> String parseCanonicalUuid(
            String rawValue,
            String fieldName,
            StreamObserver<T> responseObserver) {
        if (rawValue == null || rawValue.isBlank()) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription(fieldName + " must be a valid UUID.")
                    .asRuntimeException());
            return null;
        }
        try {
            return UUID.fromString(rawValue.trim()).toString();
        } catch (IllegalArgumentException ex) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription(fieldName + " must be a valid UUID.")
                    .asRuntimeException());
            return null;
        }
    }
}
