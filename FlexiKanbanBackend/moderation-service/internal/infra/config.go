package infra

import (
	"os"
	"strconv"
	"strings"

	"moderation-service/internal/domain"
)

type Config struct {
	HTTPAddr                     string
	MongoURI                     string
	MongoDatabase                string
	UserServiceBaseURL           string
	UserServiceTimeoutSeconds    int
	AdminAPIKey                  string
	AdminPanelSigningSecret      string
	KafkaBrokers                 []string
	KafkaRoutes                  []KafkaRoute
	KafkaWorkers                 int
	EODEnabled                   bool
	EODHour                      int
	EODMinute                    int
	AutoBanThreshold             int
	HardSimilarityThreshold      float64
	WarnSimilarityThreshold      float64
	HardDeviationThreshold       float64
	HardMaskedDeviationThreshold float64
	ImageBlockDistance           int
	ImageWarnDistance            int
	MaxTextBytes                 int64
	MaxFileBytes                 int64
}

type KafkaRoute struct {
	SourceService string
	JobsTopic     string
	ResultsTopic  string
	GroupID       string
}

func LoadConfig() (*Config, error) {
	httpAddr := getenvDefault("MODERATION_HTTP_ADDR", ":8087")
	mongoURI := strings.TrimSpace(firstNonEmpty(os.Getenv("MONGODB_URI"), os.Getenv("MODERATION_MONGO_URI")))
	if mongoURI == "" {
		return nil, domain.ErrMongoURIRequired
	}
	mongoDatabase := strings.TrimSpace(firstNonEmpty(os.Getenv("MONGODB_DATABASE"), os.Getenv("MODERATION_MONGO_DATABASE"), "moderation"))
	legacyJobsTopic := strings.TrimSpace(os.Getenv("MODERATION_KAFKA_JOBS_TOPIC"))
	legacyResultsTopic := strings.TrimSpace(os.Getenv("MODERATION_KAFKA_RESULTS_TOPIC"))
	legacyGroupID := strings.TrimSpace(os.Getenv("MODERATION_KAFKA_GROUP_ID"))
	legacyProjectGroupID := ""
	legacyChatGroupID := ""
	if legacyGroupID != "" {
		legacyProjectGroupID = legacyGroupID + "-project"
		legacyChatGroupID = legacyGroupID + "-chat"
	}

	projectRoute := KafkaRoute{
		SourceService: "project-service",
		JobsTopic: firstNonEmpty(
			os.Getenv("MODERATION_KAFKA_PROJECT_JOBS_TOPIC"),
			os.Getenv("PROJECT_MODERATION_KAFKA_JOBS_TOPIC"),
			legacyJobsTopic,
			"moderation-project-jobs",
		),
		ResultsTopic: firstNonEmpty(
			os.Getenv("MODERATION_KAFKA_PROJECT_RESULTS_TOPIC"),
			os.Getenv("PROJECT_MODERATION_KAFKA_RESULTS_TOPIC"),
			legacyResultsTopic,
			"moderation-project-results",
		),
		GroupID: firstNonEmpty(
			os.Getenv("MODERATION_KAFKA_PROJECT_GROUP_ID"),
			legacyProjectGroupID,
			"moderation-service-project",
		),
	}
	chatRoute := KafkaRoute{
		SourceService: "chat-service",
		JobsTopic: firstNonEmpty(
			os.Getenv("MODERATION_KAFKA_CHAT_JOBS_TOPIC"),
			os.Getenv("CHAT_MODERATION_JOBS_TOPIC"),
			legacyJobsTopic,
			"moderation-chat-jobs",
		),
		ResultsTopic: firstNonEmpty(
			os.Getenv("MODERATION_KAFKA_CHAT_RESULTS_TOPIC"),
			os.Getenv("CHAT_MODERATION_RESULTS_TOPIC"),
			legacyResultsTopic,
			"moderation-chat-results",
		),
		GroupID: firstNonEmpty(
			os.Getenv("MODERATION_KAFKA_CHAT_GROUP_ID"),
			legacyChatGroupID,
			"moderation-service-chat",
		),
	}
	routes := make([]KafkaRoute, 0, 2)
	if projectRoute.JobsTopic != "" && projectRoute.ResultsTopic != "" {
		routes = append(routes, projectRoute)
	}
	if chatRoute.JobsTopic != "" && chatRoute.ResultsTopic != "" {
		routes = append(routes, chatRoute)
	}

	return &Config{
		HTTPAddr:                     httpAddr,
		MongoURI:                     mongoURI,
		MongoDatabase:                mongoDatabase,
		UserServiceBaseURL:           firstNonEmpty(os.Getenv("MODERATION_USER_SERVICE_BASE_URL"), os.Getenv("USER_SERVICE_BASE_URL"), "http://user-service:8080"),
		UserServiceTimeoutSeconds:    getenvInt("MODERATION_USER_SERVICE_TIMEOUT_SECONDS", 5),
		AdminAPIKey:                  strings.TrimSpace(os.Getenv("ADMIN_API_KEY")),
		AdminPanelSigningSecret:      firstNonEmpty(os.Getenv("MODERATION_ADMIN_PANEL_SIGNING_SECRET"), os.Getenv("ADMIN_PANEL_REQUEST_SIGNING_SECRET")),
		KafkaBrokers:                 splitAndTrim(getenvDefault("MODERATION_KAFKA_BROKERS", "kafka-moderation:9092")),
		KafkaRoutes:                  routes,
		KafkaWorkers:                 getenvInt("MODERATION_KAFKA_WORKERS", 4),
		EODEnabled:                   getenvBool("MODERATION_EOD_ENABLED", true),
		EODHour:                      getenvInt("MODERATION_EOD_HOUR", 11),
		EODMinute:                    getenvInt("MODERATION_EOD_MINUTE", 0),
		AutoBanThreshold:             getenvInt("AUTO_BAN_THRESHOLD", 3),
		HardSimilarityThreshold:      getenvFloat("HARD_SIMILARITY_THRESHOLD", 0.86),
		WarnSimilarityThreshold:      getenvFloat("WARN_SIMILARITY_THRESHOLD", 0.72),
		HardDeviationThreshold:       getenvFloat("HARD_DEVIATION_THRESHOLD", 0.67),
		HardMaskedDeviationThreshold: getenvFloat("HARD_MASKED_DEVIATION_THRESHOLD", 0.60),
		ImageBlockDistance:           getenvInt("IMAGE_BLOCK_DISTANCE", 8),
		ImageWarnDistance:            getenvInt("IMAGE_WARN_DISTANCE", 14),
		MaxTextBytes:                 int64(getenvInt("MAX_TEXT_BYTES", 200_000)),
		MaxFileBytes:                 int64(getenvInt("MAX_FILE_BYTES", 5_000_000)),
	}, nil
}

func getenvBool(key string, fallback bool) bool {
	if raw := strings.TrimSpace(os.Getenv(key)); raw != "" {
		switch strings.ToLower(raw) {
		case "1", "true", "yes", "on":
			return true
		case "0", "false", "no", "off":
			return false
		}
	}
	return fallback
}

func splitAndTrim(raw string) []string {
	parts := strings.Split(strings.TrimSpace(raw), ",")
	out := make([]string, 0, len(parts))
	for _, part := range parts {
		trimmed := strings.TrimSpace(part)
		if trimmed != "" {
			out = append(out, trimmed)
		}
	}
	return out
}

func firstNonEmpty(values ...string) string {
	for _, value := range values {
		if strings.TrimSpace(value) != "" {
			return strings.TrimSpace(value)
		}
	}
	return ""
}

func getenvDefault(key, fallback string) string {
	if raw := strings.TrimSpace(os.Getenv(key)); raw != "" {
		return raw
	}
	return fallback
}

func getenvInt(key string, fallback int) int {
	if raw := strings.TrimSpace(os.Getenv(key)); raw != "" {
		if val, err := strconv.Atoi(raw); err == nil {
			return val
		}
	}
	return fallback
}

func getenvFloat(key string, fallback float64) float64 {
	if raw := strings.TrimSpace(os.Getenv(key)); raw != "" {
		if val, err := strconv.ParseFloat(raw, 64); err == nil {
			return val
		}
	}
	return fallback
}
