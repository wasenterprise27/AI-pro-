import fs from 'node:fs';
import path from 'node:path';
import type { Pool } from 'pg';
import { loadConfig } from '../config.js';
import { createPgPool } from './pool.js';
import { logger } from '../utils/logger.js';

export function resolveMigrationsDir(): string {
  const candidates = [
    path.resolve(process.cwd(), 'migrations'),
    path.resolve(__dirname, '../../migrations'),
  ];
  for (const dir of candidates) {
    if (fs.existsSync(dir) && fs.statSync(dir).isDirectory()) {
      return dir;
    }
  }
  throw new Error(`Migrations directory not found. Checked: ${candidates.join(', ')}`);
}

export async function runMigrations(pool: Pool): Promise<string[]> {
  const migrationsDir = resolveMigrationsDir();
  const files = fs
    .readdirSync(migrationsDir)
    .filter((f) => f.endsWith('.sql'))
    .sort();

  await pool.query(`
    CREATE TABLE IF NOT EXISTS schema_migrations (
      filename TEXT PRIMARY KEY,
      applied_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );
  `);

  const appliedRes = await pool.query<{ filename: string }>(
    'SELECT filename FROM schema_migrations'
  );
  const alreadyApplied = new Set(appliedRes.rows.map((r) => r.filename));
  const newlyApplied: string[] = [];

  for (const file of files) {
    if (alreadyApplied.has(file)) {
      continue;
    }
    const fullPath = path.join(migrationsDir, file);
    const sql = fs.readFileSync(fullPath, 'utf8');
    const client = await pool.connect();
    try {
      await client.query('BEGIN');
      await client.query(sql);
      await client.query('INSERT INTO schema_migrations (filename) VALUES ($1)', [file]);
      await client.query('COMMIT');
      newlyApplied.push(file);
      logger.info('Applied PostgreSQL migration', { file });
    } catch (error) {
      await client.query('ROLLBACK');
      logger.error('Failed PostgreSQL migration', {
        file,
        error: error instanceof Error ? error.message : 'Unknown error',
      });
      throw error;
    } finally {
      client.release();
    }
  }

  return newlyApplied;
}

if (typeof require !== 'undefined' && require.main === module) {
  const config = loadConfig();
  const created = createPgPool(config);
  if (!created) {
    logger.error(
      'Cannot run migrations: PostgreSQL is not configured. Set DATABASE_URL or INSTANCE_CONNECTION_NAME / DB_HOST + DB_NAME + DB_USER + DB_PASSWORD.'
    );
    process.exit(1);
  }
  runMigrations(created.pool)
    .then(async (applied) => {
      logger.info('PostgreSQL migrations complete', { appliedCount: applied.length, applied });
      await created.pool.end();
      process.exit(0);
    })
    .catch(async (err) => {
      logger.error('Migration execution failed', {
        error: err instanceof Error ? err.message : String(err),
      });
      await created.pool.end();
      process.exit(1);
    });
}
