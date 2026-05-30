package app

import (
 "testing"
 "github.com/google/uuid"
 "project-service-main/internal/domain"
)

func TestExternalBuildProjectTemplateStructure(t *testing.T) {
 t.Parallel()

 commentPtr := new(string)
 *commentPtr = "project comment"
 favoritePtr := new(bool)
 *favoritePtr = true
 freqPtr := new(string)
 *freqPtr = "1h"

 project := new(domain.Project)
 project.Title = "Project X"
 project.Comment = commentPtr
 project.BoardStyle = map[string]interface{}{"theme": "dark"}
 project.Favorite = favoritePtr
 project.VisibleForRoles = []string{"admin"}
 project.TaskReminderFrequency = freqPtr

 structure := buildProjectTemplateStructure(project)
 if structure == nil {
 t.Fatalf("expected.structure non-nil")
 }
 if structure["title"] != "Project X" {
 t.Fatalf("expected.title=Project X actual=%v", structure["title"])
 }
 if structure["comment"] != "project comment" {
 t.Fatalf("expected.comment=project comment actual=%v", structure["comment"])
 }
 if structure["favorite"] != true {
 t.Fatalf("expected.favorite=true actual=%v", structure["favorite"])
 }
 if structure["task_reminder_frequency"] != "1h" {
 t.Fatalf("expected.frequency=1h actual=%v", structure["task_reminder_frequency"])
 }
}

func TestExternalCoerceTemplateRoleList(t *testing.T) {
 t.Parallel()

 fromStringSlice := coerceTemplateRoleList([]string{" admin ", "viewer", ""})
 if len(fromStringSlice) != 2 {
 t.Fatalf("input.string-slice expected.len=2 actual.len=%d", len(fromStringSlice))
 }

 fromAnySlice := coerceTemplateRoleList([]interface{}{" admin ", 10, "viewer"})
 if len(fromAnySlice) != 2 {
 t.Fatalf("input.any-slice expected.len=2 actual.len=%d", len(fromAnySlice))
 }

 if coerceTemplateRoleList("invalid") != nil {
 t.Fatalf("input.invalid expected.nil")
 }
}

func TestExternalDedupeProjectIDs(t *testing.T) {
 t.Parallel()

 id1 := uuid.New()
 id2 := uuid.New()
 values := []uuid.UUID{uuid.Nil, id1, id1, id2}
 deduped := dedupeProjectIDs(values)
 if len(deduped) != 2 {
 t.Fatalf("input.values expected.unique=2 actual.unique=%d", len(deduped))
 }
 if deduped[0] != id1 {
 t.Fatalf("expected.first=id1 actual.first=%s", deduped[0])
 }
 if deduped[1] != id2 {
 t.Fatalf("expected.second=id2 actual.second=%s", deduped[1])
 }
}
