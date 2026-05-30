package db

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/lib/pq"
	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
)

// PostgresProjectRepository persists projects in PostgreSQL.
type PostgresProjectRepository struct {
	conn *sql.DB
}

func NewPostgresProjectRepository(conn *sql.DB) ports.ProjectRepository {
	return &PostgresProjectRepository{conn: conn}
}

func (r *PostgresProjectRepository) Create(ctx context.Context, p *domain.Project) error {
	tx, err := r.conn.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() {
		_ = tx.Rollback()
	}()

	var boardStyle []byte
	if p.BoardStyle != nil {
		boardStyle, err = json.Marshal(p.BoardStyle)
		if err != nil {
			return domain.ErrInvalidInput
		}
	}
	statusPayload, err := marshalJSONMap(p.Status)
	if err != nil {
		return domain.ErrInvalidInput
	}

	var visibleRoles any
	if len(p.VisibleForRoles) > 0 {
		visibleRoles = pq.Array(p.VisibleForRoles)
	}
	favorite := false
	if p.Favorite != nil {
		favorite = *p.Favorite
	}

	_, err = tx.ExecContext(ctx, `
        INSERT INTO project (id, user_id, title, comment, is_deleted, board_style, is_favorite, visible_for_roles, task_reminder_frequency, task_reminder_next_send, avatar_path, avatar_file_type)
        VALUES ($1, $2, $3, $4, false, $5, $6, $7, $8, $9, $10, $11)
    `,
		p.ID,
		p.UserID,
		p.Title,
		nullableString(p.Comment),
		nullableJSON(boardStyle),
		favorite,
		visibleRoles,
		nullableString(p.TaskReminderFrequency),
		nullableTime(p.TaskReminderNextSend),
		nullableString(p.AvatarPath),
		nullableString(p.AvatarFileType),
	)
	if err != nil {
		return err
	}

	order, err := nextProjectOrder(ctx, tx, p.UserID)
	if err != nil {
		return err
	}
	p.Position = &order

	posPayload, err := json.Marshal(map[string]int{"order": order})
	if err != nil {
		return domain.ErrInvalidInput
	}

	_, err = tx.ExecContext(ctx, `
        INSERT INTO project_position (id, position)
        VALUES ($1, $2)
    `, p.ID, posPayload)
	if err != nil {
		return err
	}

	if statusPayload != nil {
		_, err = tx.ExecContext(ctx, `
        INSERT INTO project_status (id, status)
        VALUES ($1, $2)
        ON CONFLICT (id) DO UPDATE SET status = EXCLUDED.status
    `, p.ID, nullableJSON(statusPayload))
		if err != nil {
			return err
		}
	}

	if err := tx.Commit(); err != nil {
		return err
	}
	return nil
}

func (r *PostgresProjectRepository) Update(ctx context.Context, update *domain.ProjectUpdate) error {
	if update == nil {
		return domain.ErrInvalidInput
	}

	setClauses := make([]string, 0, 5)
	args := make([]any, 0, 7)
	idx := 1

	if update.Title != nil {
		setClauses = append(setClauses, fmt.Sprintf("title = $%d", idx))
		args = append(args, *update.Title)
		idx++
	}
	if update.Comment != nil {
		setClauses = append(setClauses, fmt.Sprintf("comment = $%d", idx))
		args = append(args, *update.Comment)
		idx++
	}
	if update.BoardStyle != nil {
		payload, err := json.Marshal(*update.BoardStyle)
		if err != nil {
			return domain.ErrInvalidInput
		}
		setClauses = append(setClauses, fmt.Sprintf("board_style = $%d", idx))
		args = append(args, nullableJSON(payload))
		idx++
	}
	if update.Favorite != nil {
		setClauses = append(setClauses, fmt.Sprintf("is_favorite = $%d", idx))
		args = append(args, *update.Favorite)
		idx++
	}
	if update.VisibleForRoles != nil {
		setClauses = append(setClauses, fmt.Sprintf("visible_for_roles = $%d", idx))
		args = append(args, pq.Array(*update.VisibleForRoles))
		idx++
	}
	if update.TaskReminderFrequency != nil {
		setClauses = append(setClauses, fmt.Sprintf("task_reminder_frequency = $%d", idx))
		args = append(args, *update.TaskReminderFrequency)
		idx++
	}
	if update.TaskReminderNextSend != nil {
		setClauses = append(setClauses, fmt.Sprintf("task_reminder_next_send = $%d", idx))
		args = append(args, *update.TaskReminderNextSend)
		idx++
	}
	var statusPayload []byte
	if update.Status != nil {
		payload, err := marshalJSONMap(*update.Status)
		if err != nil {
			return domain.ErrInvalidInput
		}
		statusPayload = payload
	}
	if len(setClauses) == 0 && update.Status == nil {
		return domain.ErrInvalidInput
	}

	tx, err := r.conn.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() {
		_ = tx.Rollback()
	}()

	if len(setClauses) > 0 {
		setClauses = append(setClauses, "updated_at = CURRENT_TIMESTAMP")
		args = append(args, update.ID, update.UserID, update.UserID)
		query := fmt.Sprintf(`
        UPDATE project AS p
        SET %s
        WHERE p.id = $%d
          AND p.user_id = $%d
          AND p.is_deleted = false
          AND NOT EXISTS (
              SELECT 1
              FROM project_user_hidden h
              WHERE h.project_id = p.id AND h.user_id = $%d
          )
    `, strings.Join(setClauses, ", "), idx, idx+1, idx+2)

		result, err := tx.ExecContext(ctx, query, args...)
		if err != nil {
			return err
		}
		rows, err := result.RowsAffected()
		if err != nil {
			return err
		}
		if rows == 0 {
			return domain.ErrNotFound
		}
	} else {
		var exists bool
		if err := tx.QueryRowContext(ctx, `
        SELECT EXISTS (
            SELECT 1
            FROM project p
            WHERE p.id = $1
              AND p.user_id = $2
              AND p.is_deleted = false
              AND NOT EXISTS (
                  SELECT 1
                  FROM project_user_hidden h
                  WHERE h.project_id = p.id AND h.user_id = $3
              )
        )
    `, update.ID, update.UserID, update.UserID).Scan(&exists); err != nil {
			return err
		}
		if !exists {
			return domain.ErrNotFound
		}
	}

	if update.Status != nil {
		if _, err := tx.ExecContext(ctx, `
        INSERT INTO project_status (id, status)
        VALUES ($1, $2)
        ON CONFLICT (id) DO UPDATE SET status = EXCLUDED.status
    `, update.ID, nullableJSON(statusPayload)); err != nil {
			return err
		}
	}

	if err := tx.Commit(); err != nil {
		return err
	}
	return nil
}

func (r *PostgresProjectRepository) Delete(ctx context.Context, id uuid.UUID, userID uuid.UUID) error {
	tx, err := r.conn.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() {
		_ = tx.Rollback()
	}()

	var existingProjectID uuid.UUID
	if err := tx.QueryRowContext(ctx, `
        SELECT id
        FROM project
        WHERE id = $1 AND is_deleted = false
        FOR UPDATE
    `, id).Scan(&existingProjectID); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return domain.ErrNotFound
		}
		return err
	}

	var hasAccess bool
	if err := tx.QueryRowContext(ctx, `
        SELECT project_has_access($1, $2)
    `, id, userID).Scan(&hasAccess); err != nil {
		return err
	}
	if !hasAccess {
		return domain.ErrNotFound
	}

	if _, err := tx.ExecContext(ctx, `
        INSERT INTO project_user_hidden (project_id, user_id, hidden_at)
        VALUES ($1, $2, CURRENT_TIMESTAMP)
        ON CONFLICT (project_id, user_id)
        DO UPDATE SET hidden_at = EXCLUDED.hidden_at
    `, id, userID); err != nil {
		return err
	}

	if _, err := tx.ExecContext(ctx, `
        UPDATE project AS p
        SET is_deleted = true,
            updated_at = CURRENT_TIMESTAMP
        WHERE p.id = $1
          AND p.is_deleted = false
          AND NOT EXISTS (
              SELECT 1
              FROM (
                  SELECT p.user_id AS user_id
                  UNION
                  SELECT i.invitee_id AS user_id
                  FROM invitation i
                  WHERE i.project_id = p.id
                    AND i.is_active = true
              ) AS participants
              WHERE NOT EXISTS (
                  SELECT 1
                  FROM project_user_hidden h
                  WHERE h.project_id = p.id
                    AND h.user_id = participants.user_id
              )
          )
    `, id); err != nil {
		return err
	}

	if err := tx.Commit(); err != nil {
		return err
	}
	return nil
}

func (r *PostgresProjectRepository) GetByID(ctx context.Context, id uuid.UUID, userID uuid.UUID) (*domain.Project, error) {
	row := r.conn.QueryRowContext(ctx, `
		SELECT p.id,
               p.user_id,
               p.title,
               p.title_moderated,
               p.comment,
               p.comment_moderated,
               p.is_deleted,
               p.board_style,
               ps.status,
               p.avatar_path,
               p.avatar_file_type,
               p.avatar_needs_blur,
               p.avatar_moderation_pending,
               p.avatar_moderation_hash,
               p.is_favorite,
               p.visible_for_roles,
               p.task_reminder_frequency,
               p.task_reminder_next_send,
               p.created_at,
               p.updated_at,
               pp.position
        FROM project p
        LEFT JOIN project_status ps ON ps.id = p.id
        LEFT JOIN project_position pp ON pp.id = p.id
        WHERE p.id = $1 AND p.is_deleted = false AND project_has_access(p.id, $2)
    `, id, userID)

	project, err := scanProject(row)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, domain.ErrNotFound
		}
		return nil, err
	}
	return project, nil
}

func (r *PostgresProjectRepository) GetByIDs(ctx context.Context, ids []uuid.UUID, userID uuid.UUID) ([]*domain.Project, error) {
	if len(ids) == 0 {
		return nil, nil
	}

	rows, err := r.conn.QueryContext(ctx, `
		SELECT p.id,
               p.user_id,
               p.title,
               p.title_moderated,
               p.comment,
               p.comment_moderated,
               p.is_deleted,
               p.board_style,
               ps.status,
               p.avatar_path,
               p.avatar_file_type,
               p.avatar_needs_blur,
               p.avatar_moderation_pending,
               p.avatar_moderation_hash,
               p.is_favorite,
               p.visible_for_roles,
               p.task_reminder_frequency,
               p.task_reminder_next_send,
               p.created_at,
               p.updated_at,
               pp.position
        FROM project p
        LEFT JOIN project_status ps ON ps.id = p.id
        LEFT JOIN project_position pp ON pp.id = p.id
        WHERE p.id = ANY($1) AND p.is_deleted = false AND project_has_access(p.id, $2)
	`, pq.Array(ids), userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	projects := make([]*domain.Project, 0, len(ids))
	for rows.Next() {
		project, err := scanProject(rows)
		if err != nil {
			return nil, err
		}
		projects = append(projects, project)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	return projects, nil
}

func (r *PostgresProjectRepository) ListByUser(ctx context.Context, userID uuid.UUID) ([]*domain.Project, error) {
	rows, err := r.conn.QueryContext(ctx, `
		SELECT p.id,
               p.user_id,
               p.title,
               p.title_moderated,
               p.comment,
               p.comment_moderated,
               p.is_deleted,
               p.board_style,
               ps.status,
               p.avatar_path,
               p.avatar_file_type,
               p.avatar_needs_blur,
               p.avatar_moderation_pending,
               p.avatar_moderation_hash,
               p.is_favorite,
               p.visible_for_roles,
               p.task_reminder_frequency,
               p.task_reminder_next_send,
               p.created_at,
               p.updated_at,
               pp.position
        FROM project p
        LEFT JOIN project_status ps ON ps.id = p.id
        LEFT JOIN project_position pp ON pp.id = p.id
        WHERE p.is_deleted = false AND project_has_access(p.id, $1)
        ORDER BY COALESCE((pp.position->>'order')::int, 0), p.title
    `, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	var projects []*domain.Project
	for rows.Next() {
		project, err := scanProject(rows)
		if err != nil {
			return nil, err
		}
		projects = append(projects, project)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	return projects, nil
}

func (r *PostgresProjectRepository) CountByUser(ctx context.Context, userID uuid.UUID) (int, error) {
	var count int
	if err := r.conn.QueryRowContext(ctx, `
        SELECT COUNT(*)
        FROM project p
        WHERE p.user_id = $1
          AND p.is_deleted = false
          AND NOT EXISTS (
              SELECT 1
              FROM project_user_hidden h
              WHERE h.project_id = p.id AND h.user_id = $1
          )
    `, userID).Scan(&count); err != nil {
		return 0, err
	}
	return count, nil
}

func (r *PostgresProjectRepository) Reorder(ctx context.Context, userID uuid.UUID, orderedIDs []uuid.UUID) error {
	if len(orderedIDs) == 0 {
		return domain.ErrInvalidInput
	}

	tx, err := r.conn.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() {
		_ = tx.Rollback()
	}()

	existing, err := fetchProjectIDs(ctx, tx, userID)
	if err != nil {
		return err
	}
	if len(existing) != len(orderedIDs) {
		return domain.ErrInvalidInput
	}
	for _, id := range orderedIDs {
		if _, ok := existing[id]; !ok {
			return domain.ErrInvalidInput
		}
	}

	stmt, err := tx.PrepareContext(ctx, `
        INSERT INTO project_position (id, position)
        VALUES ($1, $2)
        ON CONFLICT (id) DO UPDATE SET position = EXCLUDED.position
    `)
	if err != nil {
		return err
	}
	defer stmt.Close()

	for idx, id := range orderedIDs {
		payload, err := json.Marshal(map[string]int{"order": idx})
		if err != nil {
			return domain.ErrInvalidInput
		}
		if _, err := stmt.ExecContext(ctx, id, payload); err != nil {
			return err
		}
	}

	if err := tx.Commit(); err != nil {
		return err
	}
	return nil
}

func (r *PostgresProjectRepository) CreateTemplate(ctx context.Context, template *domain.ProjectTemplate) error {
	if template == nil {
		return domain.ErrInvalidInput
	}

	structurePayload, err := marshalJSONMap(template.Structure)
	if err != nil {
		return domain.ErrInvalidInput
	}
	statusPayload, err := marshalJSONMap(template.Status)
	if err != nil {
		return domain.ErrInvalidInput
	}

	var whoCanUse any
	if len(template.WhoCanUse) > 0 {
		whoCanUse = pq.Array(template.WhoCanUse)
	}

	_, err = r.conn.ExecContext(ctx, `
        INSERT INTO project_template (id, author_id, name, who_can_use, description, comment, structure, status)
        VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
    `,
		template.ID,
		template.AuthorID,
		template.Name,
		whoCanUse,
		nullableString(template.Description),
		nullableString(template.Comment),
		nullableJSON(structurePayload),
		nullableJSON(statusPayload),
	)
	return err
}

func (r *PostgresProjectRepository) GetTemplateByID(ctx context.Context, id uuid.UUID, userID uuid.UUID) (*domain.ProjectTemplate, error) {
	row := r.conn.QueryRowContext(ctx, `
        SELECT id, author_id, name, who_can_use, description, comment, structure, status
        FROM project_template
        WHERE id = $1
          AND (author_id = $2 OR $2 = ANY(who_can_use) OR who_can_use IS NULL OR array_length(who_can_use, 1) = 0)
    `, id, userID)

	template, err := scanProjectTemplate(row)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, domain.ErrNotFound
		}
		return nil, err
	}
	return template, nil
}

func (r *PostgresProjectRepository) ListTemplates(ctx context.Context, userID uuid.UUID) ([]*domain.ProjectTemplate, error) {
	rows, err := r.conn.QueryContext(ctx, `
        SELECT id, author_id, name, who_can_use, description, comment, structure, status
        FROM project_template
        WHERE author_id = $1 OR $1 = ANY(who_can_use) OR who_can_use IS NULL OR array_length(who_can_use, 1) = 0
        ORDER BY name
    `, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	var templates []*domain.ProjectTemplate
	for rows.Next() {
		template, err := scanProjectTemplate(rows)
		if err != nil {
			return nil, err
		}
		templates = append(templates, template)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	return templates, nil
}

func (r *PostgresProjectRepository) DeleteTemplate(ctx context.Context, id uuid.UUID, userID uuid.UUID) error {
	result, err := r.conn.ExecContext(ctx, `
        DELETE FROM project_template
        WHERE id = $1 AND author_id = $2
    `, id, userID)
	if err != nil {
		return err
	}
	rows, err := result.RowsAffected()
	if err != nil {
		return err
	}
	if rows == 0 {
		return domain.ErrNotFound
	}
	return nil
}

func (r *PostgresProjectRepository) UpdateAvatar(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, path string, fileType string, moderationHash *string, moderationPending bool) error {
	if strings.TrimSpace(path) == "" || strings.TrimSpace(fileType) == "" {
		return domain.ErrInvalidInput
	}
	result, err := r.conn.ExecContext(ctx, `
        UPDATE project AS p
        SET avatar_path = $1,
            avatar_file_type = $2,
            avatar_needs_blur = false,
            avatar_moderation_pending = $3,
            avatar_moderation_hash = $4
        WHERE p.id = $5
          AND p.user_id = $6
          AND p.is_deleted = false
          AND NOT EXISTS (
              SELECT 1
              FROM project_user_hidden h
              WHERE h.project_id = p.id AND h.user_id = $7
          )
    `, path, fileType, moderationPending, nullableString(moderationHash), projectID, userID, userID)
	if err != nil {
		return err
	}
	rows, err := result.RowsAffected()
	if err != nil {
		return err
	}
	if rows == 0 {
		return domain.ErrNotFound
	}
	return nil
}

func (r *PostgresProjectRepository) ClearAvatar(ctx context.Context, projectID uuid.UUID, userID uuid.UUID) error {
	result, err := r.conn.ExecContext(ctx, `
        UPDATE project AS p
        SET avatar_path = NULL,
            avatar_file_type = NULL,
            avatar_needs_blur = false,
            avatar_moderation_pending = false,
            avatar_moderation_hash = NULL
        WHERE p.id = $1
          AND p.user_id = $2
          AND p.is_deleted = false
          AND NOT EXISTS (
              SELECT 1
              FROM project_user_hidden h
              WHERE h.project_id = p.id AND h.user_id = $3
          )
    `, projectID, userID, userID)
	if err != nil {
		return err
	}
	rows, err := result.RowsAffected()
	if err != nil {
		return err
	}
	if rows == 0 {
		return domain.ErrNotFound
	}
	return nil
}

func (r *PostgresProjectRepository) AddFile(ctx context.Context, f *domain.ProjectFile, userID uuid.UUID) error {
	result, err := r.conn.ExecContext(ctx, `
        INSERT INTO project_file (id, project_id, file_url, file_type, needs_blur, moderation_pending, moderation_hash, uploaded_at)
        SELECT $1, $2, $3, $4, $5, $6, $7, $8
        WHERE EXISTS (
            SELECT 1 FROM project WHERE id = $2 AND is_deleted = false AND project_has_access(id, $9)
        )
    `, f.ID, f.ProjectID, f.FileURL, f.FileType, f.NeedsBlur, f.ModerationPending, nullableString(f.ModerationHash), f.UploadedAt, userID)
	if err != nil {
		return err
	}
	rows, err := result.RowsAffected()
	if err != nil {
		return err
	}
	if rows == 0 {
		return domain.ErrNotFound
	}
	return nil
}

func (r *PostgresProjectRepository) GetFileByID(ctx context.Context, fileID uuid.UUID, userID uuid.UUID) (*domain.ProjectFile, error) {
	row := r.conn.QueryRowContext(ctx, `
        SELECT pf.id, pf.project_id, pf.file_url, pf.file_type, pf.needs_blur, pf.moderation_pending, pf.moderation_hash, pf.uploaded_at
        FROM project_file pf
        JOIN project p ON p.id = pf.project_id
        WHERE pf.id = $1 AND p.is_deleted = false AND project_has_access(p.id, $2)
    `, fileID, userID)

	var file domain.ProjectFile
	var moderationHash sql.NullString
	if err := row.Scan(&file.ID, &file.ProjectID, &file.FileURL, &file.FileType, &file.NeedsBlur, &file.ModerationPending, &moderationHash, &file.UploadedAt); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, domain.ErrNotFound
		}
		return nil, err
	}
	if moderationHash.Valid {
		file.ModerationHash = &moderationHash.String
	}
	return &file, nil
}

func (r *PostgresProjectRepository) ListFiles(ctx context.Context, projectID uuid.UUID, userID uuid.UUID) ([]*domain.ProjectFile, error) {
	rows, err := r.conn.QueryContext(ctx, `
        SELECT pf.id, pf.project_id, pf.file_url, pf.file_type, pf.needs_blur, pf.moderation_pending, pf.moderation_hash, pf.uploaded_at
        FROM project_file pf
        JOIN project p ON p.id = pf.project_id
        WHERE pf.project_id = $1 AND p.is_deleted = false AND project_has_access(p.id, $2)
        ORDER BY pf.uploaded_at DESC
    `, projectID, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	var files []*domain.ProjectFile
	for rows.Next() {
		var file domain.ProjectFile
		var moderationHash sql.NullString
		if err := rows.Scan(&file.ID, &file.ProjectID, &file.FileURL, &file.FileType, &file.NeedsBlur, &file.ModerationPending, &moderationHash, &file.UploadedAt); err != nil {
			return nil, err
		}
		if moderationHash.Valid {
			file.ModerationHash = &moderationHash.String
		}
		files = append(files, &file)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	return files, nil
}

func (r *PostgresProjectRepository) CountFiles(ctx context.Context, projectID uuid.UUID, userID uuid.UUID) (int, error) {
	var count int
	if err := r.conn.QueryRowContext(ctx, `
        SELECT COUNT(*)
        FROM project_file pf
        JOIN project p ON p.id = pf.project_id
        WHERE pf.project_id = $1 AND p.is_deleted = false AND project_has_access(p.id, $2)
    `, projectID, userID).Scan(&count); err != nil {
		return 0, err
	}
	return count, nil
}

func (r *PostgresProjectRepository) DeleteFile(ctx context.Context, fileID uuid.UUID, userID uuid.UUID) error {
	result, err := r.conn.ExecContext(ctx, `
        DELETE FROM project_file
        WHERE id = $1 AND project_id IN (
            SELECT id FROM project WHERE is_deleted = false AND project_has_access(id, $2)
        )
    `, fileID, userID)
	if err != nil {
		return err
	}
	rows, err := result.RowsAffected()
	if err != nil {
		return err
	}
	if rows == 0 {
		return domain.ErrNotFound
	}
	return nil
}

type projectScanner interface {
	Scan(dest ...any) error
}

type positionPayload struct {
	Order *int `json:"order"`
}

func scanProject(scanner projectScanner) (*domain.Project, error) {
	var (
		project            domain.Project
		titleModerated     sql.NullString
		comment            sql.NullString
		commentModerated   sql.NullString
		boardStylePayload  []byte
		statusPayload      []byte
		avatarPath         sql.NullString
		avatarFileType     sql.NullString
		avatarNeedsBlur    bool
		avatarPending      bool
		avatarHash         sql.NullString
		favoriteRaw        sql.NullBool
		reminderFrequency  sql.NullString
		reminderNextSend   sql.NullTime
		createdAt          sql.NullTime
		updatedAt          sql.NullTime
		positionPayloadRaw []byte
		visibleRoles       []string
	)

	if err := scanner.Scan(
		&project.ID,
		&project.UserID,
		&project.Title,
		&titleModerated,
		&comment,
		&commentModerated,
		&project.IsDeleted,
		&boardStylePayload,
		&statusPayload,
		&avatarPath,
		&avatarFileType,
		&avatarNeedsBlur,
		&avatarPending,
		&avatarHash,
		&favoriteRaw,
		pq.Array(&visibleRoles),
		&reminderFrequency,
		&reminderNextSend,
		&createdAt,
		&updatedAt,
		&positionPayloadRaw,
	); err != nil {
		return nil, err
	}

	if comment.Valid {
		project.Comment = &comment.String
	}
	if titleModerated.Valid {
		project.TitleModerated = &titleModerated.String
	}
	if commentModerated.Valid {
		project.CommentModerated = &commentModerated.String
	}
	if reminderFrequency.Valid {
		project.TaskReminderFrequency = &reminderFrequency.String
	}
	if reminderNextSend.Valid {
		project.TaskReminderNextSend = &reminderNextSend.Time
	}
	if createdAt.Valid {
		project.CreatedAt = &createdAt.Time
	}
	if updatedAt.Valid {
		project.UpdatedAt = &updatedAt.Time
	}
	if len(boardStylePayload) > 0 {
		var boardStyle map[string]interface{}
		if err := json.Unmarshal(boardStylePayload, &boardStyle); err != nil {
			return nil, err
		}
		project.BoardStyle = boardStyle
	}
	if len(statusPayload) > 0 {
		statusMap, err := unmarshalJSONMap(statusPayload)
		if err != nil {
			return nil, err
		}
		project.Status = statusMap
	}
	if len(positionPayloadRaw) > 0 {
		var payload positionPayload
		if err := json.Unmarshal(positionPayloadRaw, &payload); err != nil {
			return nil, err
		}
		project.Position = payload.Order
	}
	if favoriteRaw.Valid {
		project.Favorite = &favoriteRaw.Bool
	}
	if avatarPath.Valid {
		project.AvatarPath = &avatarPath.String
		url := fmt.Sprintf("/projects/%s/avatar", project.ID)
		project.AvatarURL = &url
	}
	if avatarFileType.Valid {
		project.AvatarFileType = &avatarFileType.String
	}
	project.AvatarNeedsBlur = avatarNeedsBlur
	project.AvatarModerationPending = avatarPending
	if avatarHash.Valid {
		project.AvatarModerationHash = &avatarHash.String
	}
	project.VisibleForRoles = visibleRoles

	return &project, nil
}

type projectTemplateScanner interface {
	Scan(dest ...any) error
}

func scanProjectTemplate(scanner projectTemplateScanner) (*domain.ProjectTemplate, error) {
	var (
		template     domain.ProjectTemplate
		whoCanUse    []uuid.UUID
		description  sql.NullString
		comment      sql.NullString
		structureRaw []byte
		statusRaw    []byte
	)

	if err := scanner.Scan(
		&template.ID,
		&template.AuthorID,
		&template.Name,
		pq.Array(&whoCanUse),
		&description,
		&comment,
		&structureRaw,
		&statusRaw,
	); err != nil {
		return nil, err
	}

	if description.Valid {
		template.Description = &description.String
	}
	if comment.Valid {
		template.Comment = &comment.String
	}
	template.WhoCanUse = whoCanUse

	structureMap, err := unmarshalJSONMap(structureRaw)
	if err != nil {
		return nil, err
	}
	statusMap, err := unmarshalJSONMap(statusRaw)
	if err != nil {
		return nil, err
	}
	if len(structureMap) > 0 {
		template.Structure = structureMap
	}
	if len(statusMap) > 0 {
		template.Status = statusMap
	}

	return &template, nil
}

func nextProjectOrder(ctx context.Context, tx *sql.Tx, userID uuid.UUID) (int, error) {
	var maxOrder sql.NullInt64
	err := tx.QueryRowContext(ctx, `
        SELECT MAX((pp.position->>'order')::int)
        FROM project_position pp
        JOIN project p ON p.id = pp.id
        WHERE p.user_id = $1
          AND p.is_deleted = false
          AND NOT EXISTS (
              SELECT 1
              FROM project_user_hidden h
              WHERE h.project_id = p.id AND h.user_id = $1
          )
    `, userID).Scan(&maxOrder)
	if err != nil {
		return 0, err
	}
	if !maxOrder.Valid {
		return 0, nil
	}
	return int(maxOrder.Int64) + 1, nil
}

func fetchProjectIDs(ctx context.Context, tx *sql.Tx, userID uuid.UUID) (map[uuid.UUID]struct{}, error) {
	rows, err := tx.QueryContext(ctx, `
        SELECT p.id
        FROM project p
        WHERE p.user_id = $1
          AND p.is_deleted = false
          AND NOT EXISTS (
              SELECT 1
              FROM project_user_hidden h
              WHERE h.project_id = p.id AND h.user_id = $1
          )
    `, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	ids := make(map[uuid.UUID]struct{})
	for rows.Next() {
		var id uuid.UUID
		if err := rows.Scan(&id); err != nil {
			return nil, err
		}
		ids[id] = struct{}{}
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	return ids, nil
}

func nullableString(value *string) sql.NullString {
	if value == nil {
		return sql.NullString{}
	}
	return sql.NullString{String: *value, Valid: true}
}

func nullableTime(value *time.Time) sql.NullTime {
	if value == nil {
		return sql.NullTime{}
	}
	return sql.NullTime{Time: *value, Valid: true}
}

func nullableJSON(payload []byte) any {
	if len(payload) == 0 {
		return nil
	}
	return payload
}
