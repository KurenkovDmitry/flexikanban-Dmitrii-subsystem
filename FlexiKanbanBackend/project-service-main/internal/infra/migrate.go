package infra

import (
	"database/sql"
	"fmt"
	"log"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
)

// RunMigrations applies SQL migrations if enabled and files exist.
func RunMigrations(db *sql.DB, cfg *Config) error {
	if cfg == nil || !cfg.MigrationsEnabled {
		return nil
	}

	path, has, err := resolveMigrationsPath(cfg.MigrationsPath)
	if err != nil {
		return err
	}
	if !has {
		log.Printf("migrations: no migration files found, skipping")
		return nil
	}

	if err := ensureMigrationsTable(db); err != nil {
		return err
	}

	lockID := int64(8943271)
	if err := acquireMigrationLock(db, lockID); err != nil {
		return err
	}
	defer func() {
		if err := releaseMigrationLock(db, lockID); err != nil {
			log.Printf("migrations: release lock error: %v", err)
		}
	}()

	applied, err := loadAppliedMigrations(db)
	if err != nil {
		return err
	}

	migrations, err := collectMigrations(path)
	if err != nil {
		return err
	}
	if len(migrations) == 0 {
		log.Printf("migrations: no .up.sql files found, skipping")
		return nil
	}

	appliedCount := 0
	for _, migration := range migrations {
		if _, ok := applied[migration.Version]; ok {
			continue
		}
		if err := applyMigration(db, migration); err != nil {
			return err
		}
		appliedCount++
	}

	if appliedCount == 0 {
		log.Printf("migrations: no new migrations")
	} else {
		log.Printf("migrations: applied %d", appliedCount)
	}
	return nil
}

func resolveMigrationsPath(preferred string) (string, bool, error) {
	candidates := make([]string, 0, 3)
	if strings.TrimSpace(preferred) != "" {
		candidates = append(candidates, preferred)
	}
	candidates = append(candidates, "./migrations", "/migrations")

	for _, candidate := range candidates {
		info, err := os.Stat(candidate)
		if err != nil || !info.IsDir() {
			continue
		}
		abs, err := filepath.Abs(candidate)
		if err != nil {
			return "", false, fmt.Errorf("migrations: resolve path: %w", err)
		}
		has, err := hasSQLMigrations(abs)
		if err != nil {
			return "", false, err
		}
		if has {
			return abs, true, nil
		}
	}

	return "", false, nil
}

func hasSQLMigrations(path string) (bool, error) {
	entries, err := os.ReadDir(path)
	if err != nil {
		return false, fmt.Errorf("migrations: read dir: %w", err)
	}
	for _, entry := range entries {
		if entry.IsDir() {
			continue
		}
		name := strings.ToLower(entry.Name())
		if strings.HasSuffix(name, ".up.sql") {
			return true, nil
		}
	}
	return false, nil
}

type migrationFile struct {
	Version string
	Path    string
	Name    string
	Number  int
}

func collectMigrations(path string) ([]migrationFile, error) {
	entries, err := os.ReadDir(path)
	if err != nil {
		return nil, fmt.Errorf("migrations: read dir: %w", err)
	}

	var migrations []migrationFile
	for _, entry := range entries {
		if entry.IsDir() {
			continue
		}
		name := entry.Name()
		if !strings.HasSuffix(strings.ToLower(name), ".up.sql") {
			continue
		}
		version, number, ok := parseMigrationVersion(name)
		if !ok {
			log.Printf("migrations: skip file with unknown version format: %s", name)
			continue
		}
		migrations = append(migrations, migrationFile{
			Version: version,
			Path:    filepath.Join(path, name),
			Name:    name,
			Number:  number,
		})
	}

	sort.Slice(migrations, func(i, j int) bool {
		if migrations[i].Number != migrations[j].Number {
			return migrations[i].Number < migrations[j].Number
		}
		return migrations[i].Version < migrations[j].Version
	})

	return migrations, nil
}

func parseMigrationVersion(filename string) (string, int, bool) {
	base := strings.TrimSuffix(filename, ".up.sql")
	parts := strings.SplitN(base, "_", 2)
	if len(parts) == 0 || parts[0] == "" {
		return "", 0, false
	}
	version := parts[0]
	number, err := strconv.Atoi(version)
	if err != nil {
		number = 0
	}
	return version, number, true
}

func ensureMigrationsTable(db *sql.DB) error {
	_, err := db.Exec(`
        CREATE TABLE IF NOT EXISTS schema_migrations (
            version TEXT PRIMARY KEY,
            applied_at TIMESTAMP NOT NULL DEFAULT NOW()
        )
    `)
	if err != nil {
		return fmt.Errorf("migrations: create schema_migrations: %w", err)
	}
	return nil
}

func loadAppliedMigrations(db *sql.DB) (map[string]struct{}, error) {
	rows, err := db.Query(`SELECT version FROM schema_migrations`)
	if err != nil {
		return nil, fmt.Errorf("migrations: list applied: %w", err)
	}
	defer rows.Close()

	applied := make(map[string]struct{})
	for rows.Next() {
		var version string
		if err := rows.Scan(&version); err != nil {
			return nil, fmt.Errorf("migrations: scan applied: %w", err)
		}
		applied[version] = struct{}{}
	}
	if err := rows.Err(); err != nil {
		return nil, fmt.Errorf("migrations: iterate applied: %w", err)
	}
	return applied, nil
}

func applyMigration(db *sql.DB, migration migrationFile) error {
	payload, err := os.ReadFile(migration.Path)
	if err != nil {
		return fmt.Errorf("migrations: read %s: %w", migration.Name, err)
	}

	tx, err := db.Begin()
	if err != nil {
		return fmt.Errorf("migrations: begin %s: %w", migration.Name, err)
	}
	if _, err := tx.Exec(string(payload)); err != nil {
		_ = tx.Rollback()
		return fmt.Errorf("migrations: exec %s: %w", migration.Name, err)
	}
	if _, err := tx.Exec(`INSERT INTO schema_migrations (version, applied_at) VALUES ($1, NOW())`, migration.Version); err != nil {
		_ = tx.Rollback()
		return fmt.Errorf("migrations: mark %s: %w", migration.Name, err)
	}
	if err := tx.Commit(); err != nil {
		return fmt.Errorf("migrations: commit %s: %w", migration.Name, err)
	}
	return nil
}

func acquireMigrationLock(db *sql.DB, lockID int64) error {
	if _, err := db.Exec(`SELECT pg_advisory_lock($1)`, lockID); err != nil {
		return fmt.Errorf("migrations: acquire lock: %w", err)
	}
	return nil
}

func releaseMigrationLock(db *sql.DB, lockID int64) error {
	if _, err := db.Exec(`SELECT pg_advisory_unlock($1)`, lockID); err != nil {
		return err
	}
	return nil
}
