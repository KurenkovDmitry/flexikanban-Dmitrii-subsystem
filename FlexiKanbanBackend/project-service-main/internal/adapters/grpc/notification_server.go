package grpc

import (
	"context"
	"strings"

	"github.com/golang/protobuf/ptypes"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/metadata"
	"google.golang.org/grpc/status"

	"project-service-main/internal/app"
	"project-service-main/internal/domain"
	notificationv1 "project-service-main/proto/notification/v1"
)

const (
	defaultNotificationBatchSize = 500
	maxNotificationBatchSize     = 5000
)

type NotificationCandidatesServer struct {
	notificationv1.UnimplementedNotificationCandidatesServiceServer
	internalToken string
	uc            *app.NotificationUseCase
}

func NewNotificationCandidatesServer(internalToken string, uc *app.NotificationUseCase) *NotificationCandidatesServer {
	return &NotificationCandidatesServer{
		internalToken: strings.TrimSpace(internalToken),
		uc:            uc,
	}
}

func (s *NotificationCandidatesServer) StreamCandidates(
	req *notificationv1.StreamNotificationCandidatesRequest,
	stream notificationv1.NotificationCandidatesService_StreamCandidatesServer,
) error {
	if s == nil || s.uc == nil {
		return status.Error(codes.Internal, domain.ErrInternal.Error())
	}
	if !s.isAuthorized(stream.Context()) {
		return status.Error(codes.PermissionDenied, domain.ErrForbidden.Error())
	}

	batchSize := normalizeNotificationBatchSize(int(req.GetBatchSize()))
	return s.uc.StreamCandidates(
		stream.Context(),
		int(req.GetWindowHours()),
		int(req.GetPastHours()),
		batchSize,
		func(batch []*domain.NotificationCandidate) error {
			resp := &notificationv1.NotificationCandidatesBatch{
				Candidates: make([]*notificationv1.NotificationCandidate, 0, len(batch)),
			}
			for _, item := range batch {
				resp.Candidates = append(resp.Candidates, toProtoNotificationCandidate(item))
			}
			return stream.Send(resp)
		},
	)
}

func (s *NotificationCandidatesServer) isAuthorized(ctx context.Context) bool {
	if s == nil || strings.TrimSpace(s.internalToken) == "" {
		return false
	}
	md, ok := metadata.FromIncomingContext(ctx)
	if !ok {
		return false
	}
	for _, value := range md.Get("x-internal-token") {
		if strings.TrimSpace(value) == s.internalToken {
			return true
		}
	}
	return false
}

func normalizeNotificationBatchSize(value int) int {
	switch {
	case value <= 0:
		return defaultNotificationBatchSize
	case value > maxNotificationBatchSize:
		return maxNotificationBatchSize
	default:
		return value
	}
}

func toProtoNotificationCandidate(item *domain.NotificationCandidate) *notificationv1.NotificationCandidate {
	if item == nil {
		return &notificationv1.NotificationCandidate{}
	}

	result := &notificationv1.NotificationCandidate{
		UserId:       item.UserID.String(),
		Email:        item.Email,
		ProjectId:    item.ProjectID.String(),
		ProjectTitle: item.ProjectTitle,
		BoardId:      item.BoardID.String(),
		BoardTitle:   item.BoardTitle,
		TaskId:       item.TaskID.String(),
		TaskTitle:    item.TaskTitle,
	}

	if item.ProjectNotifyBefore != nil {
		result.ProjectNotifyBefore = *item.ProjectNotifyBefore
	}
	if item.BoardNotifyBefore != nil {
		result.BoardNotifyBefore = *item.BoardNotifyBefore
	}
	if item.ColumnID != nil {
		result.ColumnId = item.ColumnID.String()
	}
	if item.ColumnTitle != nil {
		result.ColumnTitle = *item.ColumnTitle
	}
	if item.ColumnNotifyBefore != nil {
		result.ColumnNotifyBefore = *item.ColumnNotifyBefore
	}
	if item.TaskNotifyBefore != nil {
		result.TaskNotifyBefore = *item.TaskNotifyBefore
	}
	if ts, err := ptypes.TimestampProto(item.DueAt.UTC()); err == nil {
		result.DueAt = ts
	}

	return result
}
