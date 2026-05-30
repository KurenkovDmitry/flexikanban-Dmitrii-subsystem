package app

import (
	"context"
	"testing"

	"github.com/google/uuid"
	"moderation-service/internal/domain"
)

type pipelineTestRepo struct {
	version int64
	acquire bool
	states  []domain.ModerationState
}

func (r *pipelineTestRepo) LoadLexicon(context.Context) ([]domain.LexiconTerm, error) {
	return nil, nil
}

func (r *pipelineTestRepo) LoadImageHashes(context.Context) ([]domain.ImageHash, error) {
	return nil, nil
}

func (r *pipelineTestRepo) UpsertTerm(context.Context, domain.LexiconTerm) error {
	return nil
}

func (r *pipelineTestRepo) DeleteTerm(context.Context, string) (bool, error) {
	return false, nil
}

func (r *pipelineTestRepo) RecordTermReport(context.Context, string, uuid.UUID) (int, error) {
	return 0, nil
}

func (r *pipelineTestRepo) UpsertImageHash(context.Context, domain.ImageHash) error {
	return nil
}

func (r *pipelineTestRepo) DeleteImageHash(context.Context, string) (bool, error) {
	return false, nil
}

func (r *pipelineTestRepo) RecordImageReport(context.Context, string, uuid.UUID) (int, error) {
	return 0, nil
}

func (r *pipelineTestRepo) CurrentPolicyVersion(context.Context) (int64, error) {
	return r.version, nil
}

func (r *pipelineTestRepo) UpsertModerationState(context.Context, domain.ModerationState) error {
	return nil
}

func (r *pipelineTestRepo) ListModerationStates(context.Context) ([]domain.ModerationState, error) {
	return r.states, nil
}

func (r *pipelineTestRepo) GetMeta(context.Context, string) (string, error) {
	return "", nil
}

func (r *pipelineTestRepo) SetMeta(context.Context, string, string) error {
	return nil
}

func (r *pipelineTestRepo) TryMarkEODVersion(context.Context, int64) (bool, error) {
	return r.acquire, nil
}

func TestPipelineModeration_BuildEODJobsIncludesCleanStates(t *testing.T) {
	t.Parallel()

	repo := &pipelineTestRepo{
		version: 42,
		acquire: true,
		states: []domain.ModerationState{
			{
				SourceService: "project-service",
				EntityType:    "project",
				EntityID:      "d03f3290-bdc0-47a3-98cd-8ca3ea1515cd",
				FieldName:     "title",
				RawText:       "f123f",
				ModeratedText: "f123f",
				Clean:         true,
			},
		},
	}
	service := &ModerationService{repo: repo}

	jobs, changed, err := service.BuildEODJobs(context.Background())
	if err != nil {
		t.Fatalf("input.state_count=%d expected.error=nil actual.error=%v", len(repo.states), err)
	}
	if !changed {
		t.Fatalf("input.state_count=%d expected.changed=true actual.changed=false", len(repo.states))
	}
	if len(jobs) != 1 {
		t.Fatalf("input.state_count=%d expected.jobs_count=1 actual.jobs_count=%d", len(repo.states), len(jobs))
	}
	if jobs[0].Text != "f123f" {
		t.Fatalf("input.raw_text=%q expected.job_text=%q actual.job_text=%q", "f123f", "f123f", jobs[0].Text)
	}
	if jobs[0].Cause != "end_of_day" {
		t.Fatalf("input.state_cause=%q expected.job_cause=%q actual.job_cause=%q", "end_of_day", "end_of_day", jobs[0].Cause)
	}
}

func TestPipelineModeration_BuildEODJobsSkipsEmptyRawText(t *testing.T) {
	t.Parallel()

	repo := &pipelineTestRepo{
		version: 42,
		acquire: true,
		states: []domain.ModerationState{
			{
				SourceService: "project-service",
				EntityType:    "project",
				EntityID:      "d03f3290-bdc0-47a3-98cd-8ca3ea1515cd",
				FieldName:     "title",
				RawText:       "   ",
			},
		},
	}
	service := &ModerationService{repo: repo}

	jobs, changed, err := service.BuildEODJobs(context.Background())
	if err != nil {
		t.Fatalf("input.raw_text=%q expected.error=nil actual.error=%v", "   ", err)
	}
	if !changed {
		t.Fatalf("input.state_count=%d expected.changed=true actual.changed=false", len(repo.states))
	}
	if len(jobs) != 0 {
		t.Fatalf("input.raw_text=%q expected.jobs_count=0 actual.jobs_count=%d", "   ", len(jobs))
	}
}
