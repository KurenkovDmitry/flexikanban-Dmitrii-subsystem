package app

import (
	"context"
	"fmt"
	"strings"
	"time"

	"moderation-service/internal/domain"
)

func (s *ModerationService) ProcessJob(ctx context.Context, job domain.ModerationJob) domain.ModerationResultEvent {
	now := time.Now().UTC()
	payloadType := strings.ToLower(strings.TrimSpace(job.PayloadType))
	if payloadType == "" {
		if strings.TrimSpace(job.ImageHash) != "" {
			payloadType = domain.ModerationPayloadImage
		} else {
			payloadType = domain.ModerationPayloadText
		}
	}
	result := domain.ModerationResultEvent{
		EventID:       strings.TrimSpace(job.EventID),
		SourceService: strings.TrimSpace(job.SourceService),
		EntityType:    strings.TrimSpace(job.EntityType),
		EntityID:      strings.TrimSpace(job.EntityID),
		FieldName:     strings.TrimSpace(job.FieldName),
		PayloadType:   payloadType,
		OriginalText:  job.Text,
		ImageHash:     normalizeImageHash(job.ImageHash),
		Cause:         strings.TrimSpace(job.Cause),
		Metadata:      job.Metadata,
		ModeratedAt:   now,
	}
	if result.EventID == "" {
		result.EventID = now.Format("20060102150405.000000000")
	}
	if result.SourceService == "" || result.EntityType == "" || result.EntityID == "" || result.FieldName == "" {
		result.Status = domain.ModerationStatusError
		result.Error = "invalid moderation job payload"
		return result
	}

	switch payloadType {
	case domain.ModerationPayloadImage:
		if strings.TrimSpace(result.ImageHash) == "" {
			result.Status = domain.ModerationStatusError
			result.Error = "invalid moderation job payload"
			return result
		}
		moderated := s.ModerateImageHash(result.ImageHash)
		result.Status = domain.ModerationStatusReady
		result.ImageHash = moderated.Hash
		result.ImageStatus = string(moderated.Status)
		result.NeedsBlur = moderated.Status != domain.ImageStatusClean
		result.Clean = !result.NeedsBlur
		if moderated.Warning != "" {
			result.Warnings = []string{moderated.Warning}
		}
	default:
		moderated, err := s.ModerateText(ctx, job.Text)
		if err != nil {
			result.Status = domain.ModerationStatusError
			result.Error = err.Error()
			return result
		}
		result.Status = domain.ModerationStatusReady
		result.ModeratedText = moderated.Text
		result.Clean = moderated.Clean
		result.Warnings = moderated.Warnings
	}

	policyVer, err := s.repo.CurrentPolicyVersion(ctx)
	if err == nil {
		state := domain.ModerationState{
			SourceService: result.SourceService,
			EntityType:    result.EntityType,
			EntityID:      result.EntityID,
			FieldName:     result.FieldName,
			PayloadType:   payloadType,
			Clean:         result.Clean,
			Warnings:      result.Warnings,
			ImageHash:     result.ImageHash,
			ImageStatus:   result.ImageStatus,
			NeedsBlur:     result.NeedsBlur,
			Metadata:      result.Metadata,
			LexiconVer:    policyVer,
			UpdatedAt:     now,
		}
		if payloadType == domain.ModerationPayloadImage {
			state.RawText = ""
			state.ModeratedText = ""
		} else {
			state.RawText = result.OriginalText
			state.ModeratedText = result.ModeratedText
		}
		_ = s.repo.UpsertModerationState(ctx, state)
	}
	return result
}

func (s *ModerationService) BuildEODJobs(ctx context.Context) ([]domain.ModerationJob, bool, error) {
	currentVer, err := s.repo.CurrentPolicyVersion(ctx)
	if err != nil {
		return nil, false, err
	}
	acquired, err := s.repo.TryMarkEODVersion(ctx, currentVer)
	if err != nil {
		return nil, false, err
	}
	if !acquired {
		return nil, false, nil
	}

	states, err := s.repo.ListModerationStates(ctx)
	if err != nil {
		return nil, false, err
	}
	jobs := make([]domain.ModerationJob, 0, len(states))
	for _, state := range states {
		payloadType := strings.ToLower(strings.TrimSpace(state.PayloadType))
		if payloadType == "" {
			if strings.TrimSpace(state.ImageHash) != "" {
				payloadType = domain.ModerationPayloadImage
			} else {
				payloadType = domain.ModerationPayloadText
			}
		}
		job := domain.ModerationJob{
			EventID:       fmt.Sprintf("eod-%d", time.Now().UTC().UnixNano()),
			SourceService: state.SourceService,
			EntityType:    state.EntityType,
			EntityID:      state.EntityID,
			FieldName:     state.FieldName,
			PayloadType:   payloadType,
			Cause:         "end_of_day",
			Metadata:      state.Metadata,
			RequestedAt:   time.Now().UTC(),
		}
		if payloadType == domain.ModerationPayloadImage {
			if strings.TrimSpace(state.ImageHash) == "" {
				continue
			}
			job.ImageHash = state.ImageHash
		} else {
			if strings.TrimSpace(state.RawText) == "" {
				continue
			}
			job.Text = state.RawText
		}
		jobs = append(jobs, job)
	}

	return jobs, true, nil
}
