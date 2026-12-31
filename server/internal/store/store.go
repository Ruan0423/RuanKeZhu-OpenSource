package store

import (
	"database/sql"
	_ "modernc.org/sqlite"
	"time"
)

type Store struct{ *sql.DB }

func Open(path string) (*Store, error) {
	db, err := sql.Open("sqlite", path)
	if err != nil {
		return nil, err
	}
	db.SetMaxOpenConns(1)
	_, err = db.Exec(`CREATE TABLE IF NOT EXISTS mount_tasks (
 platform TEXT NOT NULL, account_id TEXT NOT NULL,
 status TEXT NOT NULL, encrypted_payload BLOB NOT NULL,
 created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL,
 PRIMARY KEY(platform, account_id))`)
	if err != nil {
		db.Close()
		return nil, err
	}
	return &Store{db}, nil
}
func NowMillis() int64 { return time.Now().UnixMilli() }
