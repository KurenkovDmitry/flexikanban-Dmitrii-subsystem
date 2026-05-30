package metrics

import (
	"context"
	"database/sql"
	"net/http"
	"strconv"
	"strings"
	"time"

	"github.com/go-chi/chi/v5"
	chimiddleware "github.com/go-chi/chi/v5/middleware"
	"github.com/prometheus/client_golang/prometheus"
	"github.com/prometheus/client_golang/prometheus/collectors"
	"github.com/prometheus/client_golang/prometheus/promhttp"
)

const (
	namespace = "flexikanban_project_service"
)

// ProjectMetrics aggregates Prometheus collectors for project-service.
type ProjectMetrics struct {
	registry *prometheus.Registry

	httpInflight         prometheus.Gauge
	httpRequestsTotal    *prometheus.CounterVec
	httpRequestDurations *prometheus.HistogramVec
	websocketConnections *prometheus.GaugeVec
	userSyncTotal        *prometheus.CounterVec
	safeModeNotifyTotal  *prometheus.CounterVec
}

// NewProjectMetrics builds a dedicated Prometheus registry for project-service.
func NewProjectMetrics(db *sql.DB) *ProjectMetrics {
	registry := prometheus.NewRegistry()
	metrics := &ProjectMetrics{
		registry: registry,
		httpInflight: prometheus.NewGauge(prometheus.GaugeOpts{
			Namespace: namespace,
			Name:      "http_inflight_requests",
			Help:      "Current in-flight HTTP requests.",
		}),
		httpRequestsTotal: prometheus.NewCounterVec(prometheus.CounterOpts{
			Namespace: namespace,
			Name:      "http_requests_total",
			Help:      "Total HTTP requests handled by project-service.",
		}, []string{"method", "route", "status"}),
		httpRequestDurations: prometheus.NewHistogramVec(prometheus.HistogramOpts{
			Namespace: namespace,
			Name:      "http_request_duration_seconds",
			Help:      "HTTP request duration in seconds.",
			Buckets:   prometheus.DefBuckets,
		}, []string{"method", "route", "status"}),
		websocketConnections: prometheus.NewGaugeVec(prometheus.GaugeOpts{
			Namespace: namespace,
			Name:      "websocket_connections",
			Help:      "Current active websocket connections by scope.",
		}, []string{"scope"}),
		userSyncTotal: prometheus.NewCounterVec(prometheus.CounterOpts{
			Namespace: namespace,
			Name:      "user_sync_total",
			Help:      "User sync outcomes grouped by safe-mode change flag.",
		}, []string{"outcome", "safe_mode_changed"}),
		safeModeNotifyTotal: prometheus.NewCounterVec(prometheus.CounterOpts{
			Namespace: namespace,
			Name:      "safe_mode_notifications_total",
			Help:      "Safe-mode websocket notifications emitted to project-service user rooms.",
		}, []string{"result"}),
	}
	metrics.initDashboardSeries()

	registry.MustRegister(
		collectors.NewGoCollector(),
		collectors.NewProcessCollector(collectors.ProcessCollectorOpts{}),
		metrics.httpInflight,
		metrics.httpRequestsTotal,
		metrics.httpRequestDurations,
		metrics.websocketConnections,
		metrics.userSyncTotal,
		metrics.safeModeNotifyTotal,
	)
	if db != nil {
		registry.MustRegister(newSQLGaugeCollector(db))
	}

	return metrics
}

func (m *ProjectMetrics) initDashboardSeries() {
	if m == nil {
		return
	}

	for _, scope := range []string{"project", "board"} {
		m.websocketConnections.WithLabelValues(scope).Set(0)
	}

	for _, outcome := range []string{"success", "lookup_error", "upsert_error"} {
		for _, changed := range []string{"true", "false"} {
			m.userSyncTotal.WithLabelValues(outcome, changed).Add(0)
		}
	}

	for _, result := range []string{"success", "skipped"} {
		m.safeModeNotifyTotal.WithLabelValues(result).Add(0)
	}
}

// Handler exposes the registry as a Prometheus scrape endpoint.
func (m *ProjectMetrics) Handler() http.Handler {
	if m == nil || m.registry == nil {
		return http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
			http.Error(w, http.StatusText(http.StatusServiceUnavailable), http.StatusServiceUnavailable)
		})
	}
	return promhttp.HandlerFor(m.registry, promhttp.HandlerOpts{})
}

// Middleware instruments HTTP traffic with request counters and durations.
func (m *ProjectMetrics) Middleware(next http.Handler) http.Handler {
	if m == nil || next == nil {
		return next
	}
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		started := time.Now()
		m.httpInflight.Inc()
		defer m.httpInflight.Dec()

		recorder := chimiddleware.NewWrapResponseWriter(w, r.ProtoMajor)
		next.ServeHTTP(recorder, r)

		method := sanitizeLabel(r.Method)
		route := normalizeRouteLabel(r)
		statusCode := recorder.Status()
		if statusCode == 0 {
			statusCode = http.StatusOK
		}
		status := strconv.Itoa(statusCode)

		m.httpRequestsTotal.WithLabelValues(method, route, status).Inc()
		m.httpRequestDurations.WithLabelValues(method, route, status).Observe(time.Since(started).Seconds())
	})
}

// IncWebsocketConnection increments active websocket connections for a scope.
func (m *ProjectMetrics) IncWebsocketConnection(scope string) {
	if m == nil {
		return
	}
	m.websocketConnections.WithLabelValues(sanitizeLabel(scope)).Inc()
}

// DecWebsocketConnection decrements active websocket connections for a scope.
func (m *ProjectMetrics) DecWebsocketConnection(scope string) {
	if m == nil {
		return
	}
	m.websocketConnections.WithLabelValues(sanitizeLabel(scope)).Dec()
}

// ObserveUserSync records a user sync attempt result.
func (m *ProjectMetrics) ObserveUserSync(outcome string, safeModeChanged bool) {
	if m == nil {
		return
	}
	m.userSyncTotal.WithLabelValues(sanitizeLabel(outcome), strconv.FormatBool(safeModeChanged)).Inc()
}

// ObserveSafeModeNotification records safe-mode websocket notifications.
func (m *ProjectMetrics) ObserveSafeModeNotification(result string) {
	if m == nil {
		return
	}
	m.safeModeNotifyTotal.WithLabelValues(sanitizeLabel(result)).Inc()
}

func normalizeRouteLabel(r *http.Request) string {
	if r == nil {
		return "unknown"
	}
	if routeCtx := chi.RouteContext(r.Context()); routeCtx != nil {
		if pattern := strings.TrimSpace(routeCtx.RoutePattern()); pattern != "" {
			return pattern
		}
	}
	if r.URL == nil {
		return "unknown"
	}
	path := strings.TrimSpace(r.URL.Path)
	if path == "" {
		return "unknown"
	}
	return path
}

func sanitizeLabel(value string) string {
	trimmed := strings.TrimSpace(strings.ToLower(value))
	if trimmed == "" {
		return "unknown"
	}
	replacer := strings.NewReplacer(" ", "_", "-", "_", ".", "_", "/", "_", ":", "_")
	return replacer.Replace(trimmed)
}

type sqlGaugeCollector struct {
	db      *sql.DB
	timeout time.Duration
	desc    *prometheus.Desc
	queries map[string]string
}

func newSQLGaugeCollector(db *sql.DB) *sqlGaugeCollector {
	return &sqlGaugeCollector{
		db:      db,
		timeout: 2 * time.Second,
		desc: prometheus.NewDesc(
			namespace+"_entity_total",
			"Current project-service entity totals grouped by entity.",
			[]string{"entity"},
			nil,
		),
		queries: map[string]string{
			"users":             `SELECT COUNT(*) FROM users`,
			"users_safe_mode":   `SELECT COUNT(*) FROM users WHERE safe_mode = true`,
			"projects":          `SELECT COUNT(*) FROM project WHERE is_deleted = false`,
			"boards":            `SELECT COUNT(*) FROM kanban WHERE is_deleted = false`,
			"columns":           `SELECT COUNT(*) FROM columns WHERE is_deleted = false`,
			"tasks":             `SELECT COUNT(*) FROM kanban_task WHERE is_deleted = false`,
			"project_files":     `SELECT COUNT(*) FROM project_file`,
			"board_files":       `SELECT COUNT(*) FROM kanban_file`,
			"task_files":        `SELECT COUNT(*) FROM kanban_task_files`,
			"project_templates": `SELECT COUNT(*) FROM project_template`,
			"board_templates":   `SELECT COUNT(*) FROM kanban_template`,
			"column_templates":  `SELECT COUNT(*) FROM column_template`,
			"invitations":       `SELECT COUNT(*) FROM invitation`,
			"chat_links":        `SELECT COUNT(*) FROM chat_data_mapping`,
		},
	}
}

func (c *sqlGaugeCollector) Describe(ch chan<- *prometheus.Desc) {
	ch <- c.desc
}

func (c *sqlGaugeCollector) Collect(ch chan<- prometheus.Metric) {
	if c == nil || c.db == nil {
		return
	}

	for entity, query := range c.queries {
		value := c.queryCount(query)
		ch <- prometheus.MustNewConstMetric(c.desc, prometheus.GaugeValue, value, entity)
	}
}

func (c *sqlGaugeCollector) queryCount(query string) float64 {
	ctx, cancel := context.WithTimeout(context.Background(), c.timeout)
	defer cancel()

	var count float64
	if err := c.db.QueryRowContext(ctx, query).Scan(&count); err != nil {
		return 0
	}
	return count
}
