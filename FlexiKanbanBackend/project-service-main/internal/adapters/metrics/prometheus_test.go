package metrics

import (
	"testing"

	dto "github.com/prometheus/client_model/go"
)

func TestNewProjectMetricsInitializesDashboardSeries(t *testing.T) {
	metrics := NewProjectMetrics(nil)
	families, err := metrics.registry.Gather()
	if err != nil {
		t.Fatalf("gather metrics: %v", err)
	}

	cases := []struct {
		name   string
		labels map[string]string
	}{
		{
			name:   namespace + "_websocket_connections",
			labels: map[string]string{"scope": "project"},
		},
		{
			name:   namespace + "_websocket_connections",
			labels: map[string]string{"scope": "board"},
		},
		{
			name:   namespace + "_user_sync_total",
			labels: map[string]string{"outcome": "success", "safe_mode_changed": "true"},
		},
		{
			name:   namespace + "_user_sync_total",
			labels: map[string]string{"outcome": "lookup_error", "safe_mode_changed": "false"},
		},
		{
			name:   namespace + "_safe_mode_notifications_total",
			labels: map[string]string{"result": "success"},
		},
		{
			name:   namespace + "_safe_mode_notifications_total",
			labels: map[string]string{"result": "skipped"},
		},
	}

	for _, tc := range cases {
		if !hasMetricLabels(families, tc.name, tc.labels) {
			t.Fatalf("metric series not initialized: %s %+v", tc.name, tc.labels)
		}
	}
}

func hasMetricLabels(families []*dto.MetricFamily, name string, labels map[string]string) bool {
	for _, family := range families {
		if family.GetName() != name {
			continue
		}
		for _, metric := range family.GetMetric() {
			if labelsMatch(metric.GetLabel(), labels) {
				return true
			}
		}
	}
	return false
}

func labelsMatch(pairs []*dto.LabelPair, expected map[string]string) bool {
	if len(pairs) != len(expected) {
		return false
	}
	for _, pair := range pairs {
		if expected[pair.GetName()] != pair.GetValue() {
			return false
		}
	}
	return true
}
