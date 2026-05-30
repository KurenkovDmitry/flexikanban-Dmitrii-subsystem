package invite

import (
	"os"
	"strconv"
	"strings"
	"time"
)

type Config struct {
	Brokers           string
	Topic             string
	SchemaRegistryURL string
	InviteBaseURL     string
	TokenTTL          time.Duration
}

func LoadConfig() Config {
	brokers := firstNonEmpty(
		os.Getenv("KAFKA_EMAIL_BOOTSTRAP_SERVERS"),
		os.Getenv("KAFKA_BOOTSTRAP_SERVERS_EMAIL"),
		os.Getenv("KAFKA_BOOTSTRAP_SERVERS"),
	)
	if brokers == "" {
		brokers = "localhost:9092"
	}

	topic := firstNonEmpty(os.Getenv("KAFKA_EMAIL_TOPIC"), "email-proto")
	schemaRegistryURL := firstNonEmpty(
		os.Getenv("SCHEMA_REGISTRY_URL"),
		os.Getenv("KAFKA_SCHEMA_REGISTRY_URL"),
	)
	if schemaRegistryURL == "" {
		schemaRegistryURL = "http://localhost:8081"
	}

	inviteBaseURL := strings.TrimSpace(os.Getenv("INVITE_BASE_URL"))

	ttl := 72 * time.Hour
	if raw := strings.TrimSpace(os.Getenv("INVITE_TOKEN_TTL")); raw != "" {
		if parsed, err := time.ParseDuration(raw); err == nil {
			ttl = parsed
		}
	} else if rawHours := strings.TrimSpace(os.Getenv("INVITE_TOKEN_TTL_HOURS")); rawHours != "" {
		if hours, err := strconv.Atoi(rawHours); err == nil && hours > 0 {
			ttl = time.Duration(hours) * time.Hour
		}
	}

	return Config{
		Brokers:           brokers,
		Topic:             topic,
		SchemaRegistryURL: schemaRegistryURL,
		InviteBaseURL:     inviteBaseURL,
		TokenTTL:          ttl,
	}
}

func firstNonEmpty(values ...string) string {
	for _, v := range values {
		if strings.TrimSpace(v) != "" {
			return strings.TrimSpace(v)
		}
	}
	return ""
}
