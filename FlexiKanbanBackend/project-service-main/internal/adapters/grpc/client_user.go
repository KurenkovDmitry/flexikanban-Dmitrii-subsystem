package grpc

import (
	"context"
	"database/sql"
	"fmt"
	"os"
	"strconv"
	"strings"
	"time"

	"github.com/google/uuid"
	ggrpc "google.golang.org/grpc"
	"google.golang.org/grpc/credentials/insecure"
	usersync "project-service-main/internal/sync"
	syncpb "project-service-main/internal/sync/pb"
)

// UserSyncClientConfig controls user-service gRPC synchronization.
type UserSyncClientConfig struct {
	Target          string
	RequestTimeout  time.Duration
	PollInterval    time.Duration
	FullSyncOnStart bool
}

// LoadUserSyncClientConfigFromEnv reads gRPC sync settings from environment.
func LoadUserSyncClientConfigFromEnv() UserSyncClientConfig {
	return UserSyncClientConfig{
		Target:          firstNonEmpty(os.Getenv("USER_SYNC_GRPC_TARGET"), "user-service:9093"),
		RequestTimeout:  parseDurationEnv("USER_SYNC_GRPC_REQUEST_TIMEOUT", 10*time.Second),
		PollInterval:    parseDurationEnv("USER_SYNC_GRPC_POLL_INTERVAL", 30*time.Second),
		FullSyncOnStart: parseBoolEnv("USER_SYNC_GRPC_FULL_SYNC_ON_START", true),
	}
}

// UserSyncClient wraps gRPC client for user synchronization.
type UserSyncClient struct {
	conn    *ggrpc.ClientConn
	client  syncpb.UserSyncServiceClient
	timeout time.Duration
}

// NewUserSyncClient builds a gRPC client for user-service sync endpoint.
func NewUserSyncClient(cfg UserSyncClientConfig) (*UserSyncClient, error) {
	target := strings.TrimSpace(cfg.Target)
	if target == "" {
		target = "user-service:9093"
	}
	timeout := cfg.RequestTimeout
	if timeout <= 0 {
		timeout = 10 * time.Second
	}

	dialCtx, cancel := context.WithTimeout(context.Background(), timeout)
	defer cancel()

	conn, err := ggrpc.DialContext(
		dialCtx,
		target,
		ggrpc.WithTransportCredentials(insecure.NewCredentials()),
		ggrpc.WithBlock(),
	)
	if err != nil {
		return nil, fmt.Errorf("dial user-service grpc %q: %w", target, err)
	}

	return &UserSyncClient{
		conn:    conn,
		client:  syncpb.NewUserSyncServiceClient(conn),
		timeout: timeout,
	}, nil
}

// SyncOnce fetches users from user-service and writes them into local repository.
func (c *UserSyncClient) SyncOnce(ctx context.Context, repo usersync.UserRepository, fullSync bool, lastSyncTimestamp string) (string, int, error) {
	if c == nil || c.client == nil {
		return "", 0, fmt.Errorf("user sync client is not initialized")
	}
	if repo == nil {
		return "", 0, fmt.Errorf("user repository is not initialized")
	}

	reqCtx, cancel := context.WithTimeout(ctx, c.timeout)
	defer cancel()

	resp, err := c.client.SyncUsers(reqCtx, &syncpb.UserSyncRequest{
		FullSync:          fullSync,
		LastSyncTimestamp: strings.TrimSpace(lastSyncTimestamp),
	})
	if err != nil {
		return "", 0, fmt.Errorf("sync users grpc call: %w", err)
	}

	upserted := 0
	for _, pbUser := range resp.GetUsers() {
		user, convErr := convertPBUser(pbUser)
		if convErr != nil {
			return strings.TrimSpace(resp.GetSyncTimestamp()), upserted, convErr
		}
		if err := repo.UpsertUser(reqCtx, user); err != nil {
			return strings.TrimSpace(resp.GetSyncTimestamp()), upserted, fmt.Errorf("upsert synced user %s: %w", user.ID, err)
		}
		upserted++
	}

	return strings.TrimSpace(resp.GetSyncTimestamp()), upserted, nil
}

// Close closes underlying gRPC connection.
func (c *UserSyncClient) Close() error {
	if c == nil || c.conn == nil {
		return nil
	}
	return c.conn.Close()
}

func convertPBUser(in *syncpb.User) (usersync.User, error) {
	if in == nil {
		return usersync.User{}, fmt.Errorf("empty user payload")
	}

	idRaw := strings.TrimSpace(in.GetId())
	if idRaw == "" {
		return usersync.User{}, fmt.Errorf("user id is empty")
	}
	userID, err := uuid.Parse(idRaw)
	if err != nil {
		return usersync.User{}, fmt.Errorf("invalid user id %q: %w", idRaw, err)
	}

	email := strings.TrimSpace(in.GetEmail())
	if email == "" {
		return usersync.User{}, fmt.Errorf("user %s email is empty", userID)
	}

	avatar := sql.NullString{}
	if rawAvatar := strings.TrimSpace(in.GetAvatarUrl()); rawAvatar != "" {
		avatar = sql.NullString{String: rawAvatar, Valid: true}
	}

	return usersync.User{
		ID:                            userID,
		Name:                          strings.TrimSpace(in.GetName()),
		AvatarURL:                     avatar,
		Email:                         email,
		Enabled:                       in.GetEnabled(),
		Locked:                        in.GetLocked(),
		SafeMode:                      in.GetSafeMode(),
		TechnicalNewsletterSubscribed: in.GetTechnicalNewsletterSubscribed(),
	}, nil
}

func parseDurationEnv(key string, fallback time.Duration) time.Duration {
	raw := strings.TrimSpace(os.Getenv(key))
	if raw == "" {
		return fallback
	}
	parsed, err := time.ParseDuration(raw)
	if err != nil {
		return fallback
	}
	return parsed
}

func parseBoolEnv(key string, fallback bool) bool {
	raw := strings.TrimSpace(os.Getenv(key))
	if raw == "" {
		return fallback
	}
	parsed, err := strconv.ParseBool(raw)
	if err != nil {
		return fallback
	}
	return parsed
}

func firstNonEmpty(values ...string) string {
	for _, v := range values {
		trimmed := strings.TrimSpace(v)
		if trimmed != "" {
			return trimmed
		}
	}
	return ""
}
