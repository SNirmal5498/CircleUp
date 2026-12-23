package com.circleup.group_service.grpc;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.circleup.group_service.repository.GroupMembershipRepository;
import com.circleup.grpc.group.v1.GroupServiceGrpc;
import com.circleup.grpc.group.v1.MembershipRequest;
import com.circleup.grpc.group.v1.MembershipResponse;

import io.grpc.Status;
import io.grpc.stub.StreamObserver;

/**
 * gRPC endpoint exposing group membership validation to mutually authenticated internal services.
 * Reuses {@link GroupMembershipRepository} directly without exposing JPA entities.
 */
@Service
public class GroupGrpcService extends GroupServiceGrpc.GroupServiceImplBase {

    private final GroupMembershipRepository membershipRepository;

    public GroupGrpcService(GroupMembershipRepository membershipRepository) {
        this.membershipRepository = membershipRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public void validateMembership(
            MembershipRequest request,
            StreamObserver<MembershipResponse> responseObserver) {
        String rawUserId = request != null ? request.getUserId() : null;
        String rawGroupId = request != null ? request.getGroupId() : null;

        String canonicalUserId = parseCanonicalUuid(rawUserId, "user_id", responseObserver);
        if (canonicalUserId == null) {
            return;
        }
        String canonicalGroupId = parseCanonicalUuid(rawGroupId, "group_id", responseObserver);
        if (canonicalGroupId == null) {
            return;
        }

        boolean isMember = membershipRepository.existsByGroupIdAndUserId(canonicalGroupId, canonicalUserId);
        MembershipResponse response = MembershipResponse.newBuilder()
                .setIsMember(isMember)
                .setMessage(isMember ? "User is a member of the group." : "User is not a member of the group.")
                .build();

        responseObserver.onNext(response);
        responseObserver.onCompleted();
    }

    private static String parseCanonicalUuid(
            String rawValue,
            String fieldName,
            StreamObserver<MembershipResponse> responseObserver) {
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
