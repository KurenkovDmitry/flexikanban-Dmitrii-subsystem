package db

import (
	"context"
	"database/sql"
	"fmt"
	"strings"
)

type DB struct {
	conn *sql.DB
}

func NewDB(conn *sql.DB) *DB {
	return &DB{conn: conn}
}

// Insert: универсальный insert
func (db *DB) Insert(ctx context.Context, table string, fields []string, values []any) error {
	placeholders := make([]string, len(fields))
	for i := range fields {
		placeholders[i] = fmt.Sprintf("$%d", i+1)
	}
	query := fmt.Sprintf(
		"INSERT INTO %s (%s) VALUES (%s)",
		table,
		strings.Join(fields, ", "),
		strings.Join(placeholders, ", "),
	)
	_, err := db.conn.ExecContext(ctx, query, values...)
	return err
}

// Update: универсальный update
func (db *DB) Update(ctx context.Context, table string, set map[string]any, where string, args []any) error {
	fields := make([]string, 0, len(set))
	values := make([]any, 0, len(set))
	i := 1
	for k, v := range set {
		fields = append(fields, fmt.Sprintf("%s = $%d", k, i))
		values = append(values, v)
		i++
	}
	query := fmt.Sprintf("UPDATE %s SET %s WHERE %s", table, strings.Join(fields, ", "), where)
	_, err := db.conn.ExecContext(ctx, query, append(values, args...)...)
	return err
}

// Delete: универсальный delete
func (db *DB) Delete(ctx context.Context, table, where string, args []any) error {
	query := fmt.Sprintf("DELETE FROM %s WHERE %s", table, where)
	_, err := db.conn.ExecContext(ctx, query, args...)
	return err
}

// GetOne: получить одну запись
func (db *DB) GetOne(ctx context.Context, table string, fields []string, where string, args []any, dest ...any) error {
	query := fmt.Sprintf("SELECT %s FROM %s WHERE %s LIMIT 1", strings.Join(fields, ", "), table, where)
	row := db.conn.QueryRowContext(ctx, query, args...)
	return row.Scan(dest...)
}

// GetMany: получить список строк (сканить нужно потом снаружи)
func (db *DB) GetMany(ctx context.Context, table string, fields []string, where string, args []any) (*sql.Rows, error) {
	query := fmt.Sprintf("SELECT %s FROM %s WHERE %s", strings.Join(fields, ", "), table, where)
	return db.conn.QueryContext(ctx, query, args...)
}
