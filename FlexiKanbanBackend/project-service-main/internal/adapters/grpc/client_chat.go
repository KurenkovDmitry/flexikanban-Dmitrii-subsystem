package grpc

import (
	"context"
	"fmt"
	"strings"
	"time"

	ggrpc "google.golang.org/grpc"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/credentials/insecure"
	"google.golang.org/grpc/status"

	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
	chatv1 "project-service-main/proto/chat/v1"
)

const chatServiceCreateChatMethod = "/chat.v1.ChatService/CreateChat"

// ChatProvisionClient calls chat-service CreateChat over gRPC.
type ChatProvisionClient struct {
	conn    *ggrpc.ClientConn
	target  string
	timeout time.Duration
}

// NewChatProvisionClient constructs chat-service gRPC client.
func NewChatProvisionClient(target string, timeout time.Duration) (*ChatProvisionClient, error) {
	trimmedTarget := strings.TrimSpace(target)
	if trimmedTarget == "" {
		return nil, nil
	}
	if timeout <= 0 {
		timeout = 3 * time.Second
	}

	conn, err := ggrpc.DialContext(
		context.Background(),
		trimmedTarget,
		ggrpc.WithTransportCredentials(insecure.NewCredentials()),
	)
	if err != nil {
		return nil, fmt.Errorf("dial chat-service grpc %q: %w", trimmedTarget, err)
	}

	return &ChatProvisionClient{
		conn:    conn,
		target:  trimmedTarget,
		timeout: timeout,
	}, nil
}

// CreateChat provisions a chat in chat-service synchronously over gRPC.
func (c *ChatProvisionClient) CreateChat(ctx context.Context, input ports.CreateChatInput) error {
	if c == nil || c.conn == nil {
		return domain.ErrInternal
	}
	if strings.TrimSpace(input.ChatID) == "" {
		return domain.ErrInvalidChatID
	}
	if err := input.ChatType.Validate(); err != nil {
		return err
	}

	reqCtx, cancel := context.WithTimeout(ctx, c.timeout)
	defer cancel()

	req := &chatv1.CreateChatRequest{
		Metadata: &chatv1.ChatMetadata{
			ChatId:           strings.TrimSpace(input.ChatID),
			ChatType:         toProtoChatType(input.ChatType),
			ExternalParentId: strings.TrimSpace(input.ExternalParentID),
			Title:            strings.TrimSpace(input.Title),
			AvatarUrl:        strings.TrimSpace(input.AvatarURL),
			Members:          toProtoChatMembers(input.Members),
			Extra:            mergeCreateChatExtra(input.Extra),
		},
	}

	resp := &chatv1.CreateChatResponse{}
	if err := c.conn.Invoke(reqCtx, chatServiceCreateChatMethod, req, resp); err != nil {
		return mapChatProvisionError(err)
	}
	return nil
}

func toProtoChatMembers(members []ports.ChatMemberInput) []*chatv1.ChatMember {
	if len(members) == 0 {
		return nil
	}
	out := make([]*chatv1.ChatMember, 0, len(members))
	for _, member := range members {
		out = append(out, &chatv1.ChatMember{
			UserId:      strings.TrimSpace(member.UserID),
			Role:        strings.TrimSpace(member.Role),
			DisplayName: strings.TrimSpace(member.DisplayName),
			AvatarUrl:   strings.TrimSpace(member.AvatarURL),
		})
	}
	return out
}

func mergeCreateChatExtra(extra map[string]string) map[string]string {
	merged := map[string]string{
		"source_service": "project-service",
		"provision_mode": "auto",
	}
	for key, value := range extra {
		trimmedKey := strings.TrimSpace(key)
		if trimmedKey == "" {
			continue
		}
		merged[trimmedKey] = strings.TrimSpace(value)
	}
	return merged
}

// Close closes underlying gRPC connection.
func (c *ChatProvisionClient) Close() error {
	if c == nil || c.conn == nil {
		return nil
	}
	return c.conn.Close()
}

func toProtoChatType(chatType domain.ChatType) chatv1.ChatType {
	switch chatType {
	case domain.ChatTypeTask:
		return chatv1.ChatType_CHAT_TYPE_TASK
	case domain.ChatTypeKanban:
		return chatv1.ChatType_CHAT_TYPE_KANBAN
	case domain.ChatTypeProject:
		return chatv1.ChatType_CHAT_TYPE_PROJECT
	case domain.ChatTypeUser:
		return chatv1.ChatType_CHAT_TYPE_USER
	default:
		return chatv1.ChatType_CHAT_TYPE_UNSPECIFIED
	}
}

func mapChatProvisionError(err error) error {
	switch status.Code(err) {
	case codes.InvalidArgument:
		return domain.ErrInvalidInput
	case codes.PermissionDenied:
		return domain.ErrForbidden
	case codes.AlreadyExists:
		return domain.ErrAlreadyExists
	case codes.NotFound:
		return domain.ErrNotFound
	default:
		return fmt.Errorf("chat-service create chat grpc call: %w", err)
	}
}
