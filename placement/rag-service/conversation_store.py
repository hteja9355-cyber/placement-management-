import re
import sqlite3
import uuid
from contextlib import closing
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


MAX_MESSAGE_LENGTH = 4000
CONVERSATION_ID_PATTERN = re.compile(r"^[0-9a-f]{32}$")


class ConversationNotFound(Exception):
    pass


class ConversationStorageError(Exception):
    pass


def validate_conversation_id(conversation_id: str) -> None:
    if not CONVERSATION_ID_PATTERN.fullmatch(conversation_id):
        raise ValueError("Invalid conversation_id.")


def _now() -> str:
    return datetime.now(timezone.utc).isoformat()


class ConversationStore:
    def __init__(self, database_path: str | Path, history_limit: int = 10) -> None:
        if history_limit < 1:
            raise ValueError("history_limit must be positive.")
        self.database_path = str(database_path)
        self.history_limit = history_limit

    def _connect(self) -> sqlite3.Connection:
        connection = sqlite3.connect(self.database_path, timeout=5)
        try:
            connection.row_factory = sqlite3.Row
            connection.execute("PRAGMA foreign_keys = ON")
            connection.executescript(
                """
                CREATE TABLE IF NOT EXISTS conversations (
                    conversation_id TEXT PRIMARY KEY,
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                );
                CREATE TABLE IF NOT EXISTS messages (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    conversation_id TEXT NOT NULL,
                    role TEXT NOT NULL CHECK (role IN ('user', 'assistant')),
                    content TEXT NOT NULL,
                    timestamp TEXT NOT NULL,
                    FOREIGN KEY (conversation_id)
                        REFERENCES conversations(conversation_id)
                        ON DELETE CASCADE
                );
                CREATE INDEX IF NOT EXISTS idx_messages_conversation_timestamp
                    ON messages(conversation_id, timestamp, id);
                """
            )
        except sqlite3.Error:
            connection.close()
            raise
        return connection

    @staticmethod
    def _ensure_exists(connection: sqlite3.Connection, conversation_id: str) -> None:
        row = connection.execute(
            "SELECT 1 FROM conversations WHERE conversation_id = ?",
            (conversation_id,),
        ).fetchone()
        if row is None:
            raise ConversationNotFound

    def create_conversation(self) -> dict[str, str]:
        conversation_id = uuid.uuid4().hex
        created_at = _now()
        try:
            with closing(self._connect()) as connection, connection:
                connection.execute(
                    """
                    INSERT INTO conversations (conversation_id, created_at, updated_at)
                    VALUES (?, ?, ?)
                    """,
                    (conversation_id, created_at, created_at),
                )
        except sqlite3.Error as exc:
            raise ConversationStorageError from exc
        return {
            "conversation_id": conversation_id,
            "created_at": created_at,
            "updated_at": created_at,
        }

    def get_recent_messages(self, conversation_id: str) -> list[dict[str, Any]]:
        validate_conversation_id(conversation_id)
        try:
            with closing(self._connect()) as connection, connection:
                self._ensure_exists(connection, conversation_id)
                rows = connection.execute(
                    """
                    SELECT role, content, timestamp
                    FROM messages
                    WHERE conversation_id = ?
                    ORDER BY timestamp DESC, id DESC
                    LIMIT ?
                    """,
                    (conversation_id, self.history_limit),
                ).fetchall()
        except ConversationNotFound:
            raise
        except sqlite3.Error as exc:
            raise ConversationStorageError from exc
        return [dict(row) for row in reversed(rows)]

    def get_history(self, conversation_id: str) -> dict[str, Any]:
        validate_conversation_id(conversation_id)
        try:
            with closing(self._connect()) as connection, connection:
                conversation = connection.execute(
                    """
                    SELECT conversation_id, created_at, updated_at
                    FROM conversations
                    WHERE conversation_id = ?
                    """,
                    (conversation_id,),
                ).fetchone()
                if conversation is None:
                    raise ConversationNotFound
                messages = connection.execute(
                    """
                    SELECT role, content, timestamp
                    FROM messages
                    WHERE conversation_id = ?
                    ORDER BY timestamp ASC, id ASC
                    """,
                    (conversation_id,),
                ).fetchall()
        except ConversationNotFound:
            raise
        except sqlite3.Error as exc:
            raise ConversationStorageError from exc
        return {
            **dict(conversation),
            "messages": [dict(row) for row in messages],
        }

    def save_exchange(
        self, conversation_id: str, user_content: str, assistant_content: str
    ) -> None:
        validate_conversation_id(conversation_id)
        if not user_content or not assistant_content:
            raise ValueError("Messages must not be empty.")
        if len(user_content) > MAX_MESSAGE_LENGTH or len(assistant_content) > MAX_MESSAGE_LENGTH:
            raise ValueError("Message exceeds the maximum length.")

        try:
            with closing(self._connect()) as connection, connection:
                self._ensure_exists(connection, conversation_id)
                user_timestamp = _now()
                assistant_timestamp = _now()
                connection.executemany(
                    """
                    INSERT INTO messages (conversation_id, role, content, timestamp)
                    VALUES (?, ?, ?, ?)
                    """,
                    [
                        (conversation_id, "user", user_content, user_timestamp),
                        (conversation_id, "assistant", assistant_content, assistant_timestamp),
                    ],
                )
                connection.execute(
                    "UPDATE conversations SET updated_at = ? WHERE conversation_id = ?",
                    (assistant_timestamp, conversation_id),
                )
        except ConversationNotFound:
            raise
        except sqlite3.Error as exc:
            raise ConversationStorageError from exc

    def delete_conversation(self, conversation_id: str) -> None:
        validate_conversation_id(conversation_id)
        try:
            with closing(self._connect()) as connection, connection:
                cursor = connection.execute(
                    "DELETE FROM conversations WHERE conversation_id = ?",
                    (conversation_id,),
                )
                if cursor.rowcount == 0:
                    raise ConversationNotFound
        except ConversationNotFound:
            raise
        except sqlite3.Error as exc:
            raise ConversationStorageError from exc
