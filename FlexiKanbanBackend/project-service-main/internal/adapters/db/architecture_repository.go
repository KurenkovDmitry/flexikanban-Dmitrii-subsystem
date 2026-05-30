package db

import (
	"context"
	"database/sql"
	"errors"
	"fmt"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
)

// PostgresArchitectureRepository persists architecture layers and entries in PostgreSQL.
type PostgresArchitectureRepository struct {
	conn *sql.DB
}

func NewPostgresArchitectureRepository(conn *sql.DB) ports.ArchitectureRepository {
	return &PostgresArchitectureRepository{conn: conn}
}

func (r *PostgresArchitectureRepository) ListLayers(ctx context.Context) ([]*domain.ArchitectureLayer, error) {
	rows, err := r.conn.QueryContext(ctx, `
        SELECT id, title, description, source, position
        FROM architecture_layer
        ORDER BY COALESCE(position, 2147483647), title, id
    `)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	var layers []*domain.ArchitectureLayer
	for rows.Next() {
		layer, err := scanArchitectureLayer(rows)
		if err != nil {
			return nil, err
		}
		layers = append(layers, layer)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	return layers, nil
}

func (r *PostgresArchitectureRepository) GetLayerByID(ctx context.Context, id uuid.UUID) (*domain.ArchitectureLayer, error) {
	row := r.conn.QueryRowContext(ctx, `
        SELECT id, title, description, source, position
        FROM architecture_layer
        WHERE id = $1
    `, id)
	layer, err := scanArchitectureLayer(row)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, domain.ErrNotFound
		}
		return nil, err
	}
	return layer, nil
}

func (r *PostgresArchitectureRepository) CreateLayer(ctx context.Context, layer *domain.ArchitectureLayer) error {
	if layer == nil {
		return domain.ErrInvalidInput
	}
	_, err := r.conn.ExecContext(ctx, `
        INSERT INTO architecture_layer (id, title, description, source, position)
        VALUES ($1, $2, $3, $4, $5)
    `, layer.ID, layer.Title, nullableString(layer.Description), layer.Source, layer.Position)
	return err
}

func (r *PostgresArchitectureRepository) UpdateLayer(ctx context.Context, update *domain.ArchitectureLayerUpdate) error {
	if update == nil {
		return domain.ErrInvalidInput
	}
	setClauses := make([]string, 0, 4)
	args := make([]any, 0, 5)
	idx := 1

	if update.Title != nil {
		setClauses = append(setClauses, fmt.Sprintf("title = $%d", idx))
		args = append(args, *update.Title)
		idx++
	}
	if update.Description != nil {
		setClauses = append(setClauses, fmt.Sprintf("description = $%d", idx))
		args = append(args, *update.Description)
		idx++
	}
	if update.Source != nil {
		setClauses = append(setClauses, fmt.Sprintf("source = $%d", idx))
		args = append(args, *update.Source)
		idx++
	}
	if update.Position != nil {
		setClauses = append(setClauses, fmt.Sprintf("position = $%d", idx))
		args = append(args, *update.Position)
		idx++
	}
	if len(setClauses) == 0 {
		return domain.ErrInvalidInput
	}

	args = append(args, update.ID)
	query := fmt.Sprintf(`
        UPDATE architecture_layer
        SET %s
        WHERE id = $%d
    `, joinClauses(setClauses), idx)
	result, err := r.conn.ExecContext(ctx, query, args...)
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

func (r *PostgresArchitectureRepository) DeleteLayer(ctx context.Context, id uuid.UUID) error {
	tx, err := r.conn.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() {
		_ = tx.Rollback()
	}()

	if _, err := tx.ExecContext(ctx, `DELETE FROM architecture_entry WHERE layer_id = $1`, id); err != nil {
		return err
	}
	result, err := tx.ExecContext(ctx, `DELETE FROM architecture_layer WHERE id = $1`, id)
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
	return tx.Commit()
}

func (r *PostgresArchitectureRepository) ListProjectEntries(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, taskID *uuid.UUID, layerID *uuid.UUID, sourceType string) ([]*domain.ArchitectureEntry, error) {
	rows, err := r.conn.QueryContext(ctx, `
        SELECT ae.id,
               ae.layer_id,
               al.id,
               al.title,
               al.description,
               al.source,
               al.position,
               ae.source_type,
               ae.source_id,
               ae.excerpt,
               ae.comment,
               ae.created_at
        FROM architecture_entry ae
        JOIN architecture_layer al ON al.id = ae.layer_id
        JOIN kanban_task t ON t.id = ae.source_id
        JOIN kanban k ON k.id = t.kanban_id
        WHERE k.project_id = $1
          AND project_has_access(k.project_id, $2)
          AND t.is_deleted = false
          AND k.is_deleted = false
          AND ($3::uuid IS NULL OR ae.source_id = $3)
          AND ($4::uuid IS NULL OR ae.layer_id = $4)
          AND ($5 = '' OR ae.source_type = $5)
        ORDER BY COALESCE(al.position, 2147483647), al.title, ae.created_at DESC, ae.id DESC
    `, projectID, userID, nullableUUID(taskID), nullableUUID(layerID), sourceType)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	var entries []*domain.ArchitectureEntry
	for rows.Next() {
		entry, err := scanArchitectureEntry(rows)
		if err != nil {
			return nil, err
		}
		entries = append(entries, entry)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	return entries, nil
}

func (r *PostgresArchitectureRepository) GetProjectEntryByID(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, entryID uuid.UUID) (*domain.ArchitectureEntry, error) {
	row := r.conn.QueryRowContext(ctx, `
        SELECT ae.id,
               ae.layer_id,
               al.id,
               al.title,
               al.description,
               al.source,
               al.position,
               ae.source_type,
               ae.source_id,
               ae.excerpt,
               ae.comment,
               ae.created_at
        FROM architecture_entry ae
        JOIN architecture_layer al ON al.id = ae.layer_id
        JOIN kanban_task t ON t.id = ae.source_id
        JOIN kanban k ON k.id = t.kanban_id
        WHERE ae.id = $1
          AND k.project_id = $2
          AND project_has_access(k.project_id, $3)
          AND t.is_deleted = false
          AND k.is_deleted = false
    `, entryID, projectID, userID)
	entry, err := scanArchitectureEntry(row)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, domain.ErrNotFound
		}
		return nil, err
	}
	return entry, nil
}

func (r *PostgresArchitectureRepository) CreateTaskEntry(ctx context.Context, entry *domain.ArchitectureEntry, projectID uuid.UUID, boardID uuid.UUID, taskID uuid.UUID, userID uuid.UUID) error {
	if entry == nil {
		return domain.ErrInvalidInput
	}
	tx, err := r.conn.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() {
		_ = tx.Rollback()
	}()

	if err := ensureTaskOwned(ctx, tx, taskID, boardID, projectID, userID); err != nil {
		return err
	}
	if err := ensureArchitectureLayerExists(ctx, tx, entry.LayerID); err != nil {
		return err
	}

	_, err = tx.ExecContext(ctx, `
        INSERT INTO architecture_entry (id, layer_id, source_type, source_id, excerpt, comment, created_at)
        VALUES ($1, $2, $3, $4, $5, $6, CURRENT_TIMESTAMP)
    `, entry.ID, entry.LayerID, entry.SourceType, taskID, entry.Excerpt, nullableString(entry.Comment))
	if err != nil {
		return err
	}
	return tx.Commit()
}

func (r *PostgresArchitectureRepository) UpdateProjectEntry(ctx context.Context, update *domain.ArchitectureEntryUpdate, projectID uuid.UUID, userID uuid.UUID) error {
	if update == nil {
		return domain.ErrInvalidInput
	}
	tx, err := r.conn.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() {
		_ = tx.Rollback()
	}()

	if err := ensureArchitectureEntryAccessible(ctx, tx, update.ID, projectID, userID); err != nil {
		return err
	}
	if update.LayerID != nil {
		if err := ensureArchitectureLayerExists(ctx, tx, *update.LayerID); err != nil {
			return err
		}
	}

	setClauses := make([]string, 0, 3)
	args := make([]any, 0, 4)
	idx := 1
	if update.LayerID != nil {
		setClauses = append(setClauses, fmt.Sprintf("layer_id = $%d", idx))
		args = append(args, *update.LayerID)
		idx++
	}
	if update.Excerpt != nil {
		setClauses = append(setClauses, fmt.Sprintf("excerpt = $%d", idx))
		args = append(args, *update.Excerpt)
		idx++
	}
	if update.Comment != nil {
		setClauses = append(setClauses, fmt.Sprintf("comment = $%d", idx))
		args = append(args, *update.Comment)
		idx++
	}
	if len(setClauses) == 0 {
		return domain.ErrInvalidInput
	}

	args = append(args, update.ID)
	query := fmt.Sprintf(`
        UPDATE architecture_entry
        SET %s
        WHERE id = $%d
    `, joinClauses(setClauses), idx)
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
	return tx.Commit()
}

func (r *PostgresArchitectureRepository) DeleteProjectEntry(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, entryID uuid.UUID) error {
	result, err := r.conn.ExecContext(ctx, `
        DELETE FROM architecture_entry ae
        USING kanban_task t, kanban k
        WHERE ae.id = $1
          AND t.id = ae.source_id
          AND k.id = t.kanban_id
          AND k.project_id = $2
          AND project_has_access(k.project_id, $3)
          AND t.is_deleted = false
          AND k.is_deleted = false
    `, entryID, projectID, userID)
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

type architectureLayerScanner interface {
	Scan(dest ...any) error
}

func scanArchitectureLayer(scanner architectureLayerScanner) (*domain.ArchitectureLayer, error) {
	var (
		layer       domain.ArchitectureLayer
		description sql.NullString
		position    sql.NullInt32
	)
	if err := scanner.Scan(&layer.ID, &layer.Title, &description, &layer.Source, &position); err != nil {
		return nil, err
	}
	if description.Valid {
		layer.Description = &description.String
	}
	if position.Valid {
		value := int(position.Int32)
		layer.Position = &value
	}
	return &layer, nil
}

type architectureEntryScanner interface {
	Scan(dest ...any) error
}

func scanArchitectureEntry(scanner architectureEntryScanner) (*domain.ArchitectureEntry, error) {
	var (
		entry            domain.ArchitectureEntry
		layer            domain.ArchitectureLayer
		layerDescription sql.NullString
		layerPosition    sql.NullInt32
		comment          sql.NullString
	)
	if err := scanner.Scan(
		&entry.ID,
		&entry.LayerID,
		&layer.ID,
		&layer.Title,
		&layerDescription,
		&layer.Source,
		&layerPosition,
		&entry.SourceType,
		&entry.SourceID,
		&entry.Excerpt,
		&comment,
		&entry.CreatedAt,
	); err != nil {
		return nil, err
	}
	if layerDescription.Valid {
		layer.Description = &layerDescription.String
	}
	if layerPosition.Valid {
		value := int(layerPosition.Int32)
		layer.Position = &value
	}
	entry.Layer = &layer
	if comment.Valid {
		entry.Comment = &comment.String
	}
	return &entry, nil
}

func ensureArchitectureLayerExists(ctx context.Context, tx *sql.Tx, layerID uuid.UUID) error {
	var exists bool
	if err := tx.QueryRowContext(ctx, `SELECT EXISTS (SELECT 1 FROM architecture_layer WHERE id = $1)`, layerID).Scan(&exists); err != nil {
		return err
	}
	if !exists {
		return domain.ErrNotFound
	}
	return nil
}

func ensureArchitectureEntryAccessible(ctx context.Context, tx *sql.Tx, entryID uuid.UUID, projectID uuid.UUID, userID uuid.UUID) error {
	var exists bool
	if err := tx.QueryRowContext(ctx, `
        SELECT EXISTS (
            SELECT 1
            FROM architecture_entry ae
            JOIN kanban_task t ON t.id = ae.source_id
            JOIN kanban k ON k.id = t.kanban_id
            WHERE ae.id = $1
              AND k.project_id = $2
              AND project_has_access(k.project_id, $3)
              AND t.is_deleted = false
              AND k.is_deleted = false
        )
    `, entryID, projectID, userID).Scan(&exists); err != nil {
		return err
	}
	if !exists {
		return domain.ErrNotFound
	}
	return nil
}

func joinClauses(clauses []string) string {
	if len(clauses) == 0 {
		return ""
	}
	result := clauses[0]
	for i := 1; i < len(clauses); i++ {
		result += ", " + clauses[i]
	}
	return result
}
