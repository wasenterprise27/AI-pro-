import { Pool, type PoolConfig } from 'pg';
import { isPostgresConfigured, type AppConfig } from '../config.js';
import { logger } from '../utils/logger.js';

export interface DatabaseHealth {
  configured: boolean;
  connected: boolean;
  latencyMs: number | null;
  connectionMode: 'unix_socket' | 'tcp' | 'connection_url' | 'none';
  error?: string;
}

export function buildPgPoolConfig(config: AppConfig): {
  poolConfig: PoolConfig;
  connectionMode: 'unix_socket' | 'tcp' | 'connection_url';
} | null {
  if (!isPostgresConfigured(config)) {
    return null;
  }

  if (config.databaseUrl) {
    return {
      connectionMode: 'connection_url',
      poolConfig: {
        connectionString: config.databaseUrl,
        max: 10,
        idleTimeoutMillis: 30_000,
        connectionTimeoutMillis: 10_000,
        ssl: config.dbSsl ? { rejectUnauthorized: false } : undefined,
      },
    };
  }

  // Cloud Run attaches Cloud SQL instances as a Unix domain socket at /cloudsql/<INSTANCE_CONNECTION_NAME>
  const socketHost = config.instanceConnectionName
    ? `/cloudsql/${config.instanceConnectionName}`
    : config.dbHost;

  const isUnixSocket = socketHost.startsWith('/');

  return {
    connectionMode: isUnixSocket ? 'unix_socket' : 'tcp',
    poolConfig: {
      host: socketHost,
      port: isUnixSocket ? undefined : config.dbPort,
      database: config.dbName,
      user: config.dbUser,
      password: config.dbPassword,
      max: 10,
      idleTimeoutMillis: 30_000,
      connectionTimeoutMillis: 10_000,
      ssl: !isUnixSocket && config.dbSsl ? { rejectUnauthorized: false } : undefined,
    },
  };
}

export function createPgPool(config: AppConfig): {
  pool: Pool;
  connectionMode: 'unix_socket' | 'tcp' | 'connection_url';
} | null {
  const built = buildPgPoolConfig(config);
  if (!built) {
    return null;
  }

  const pool = new Pool(built.poolConfig);
  pool.on('error', (err) => {
    logger.error('Unexpected PostgreSQL pool error', {
      message: err.message,
      connectionMode: built.connectionMode,
    });
  });

  logger.info('PostgreSQL connection pool initialized', {
    connectionMode: built.connectionMode,
    database: config.dbName,
    user: config.dbUser,
    instanceConnectionName: config.instanceConnectionName || null,
  });

  return { pool, connectionMode: built.connectionMode };
}

export async function checkDatabaseHealth(
  pool: Pool | null,
  connectionMode: 'unix_socket' | 'tcp' | 'connection_url' | 'none'
): Promise<DatabaseHealth> {
  if (!pool) {
    return {
      configured: false,
      connected: false,
      latencyMs: null,
      connectionMode: 'none',
    };
  }

  const start = Date.now();
  try {
    await pool.query('SELECT 1 AS ok');
    return {
      configured: true,
      connected: true,
      latencyMs: Date.now() - start,
      connectionMode,
    };
  } catch (error) {
    return {
      configured: true,
      connected: false,
      latencyMs: Date.now() - start,
      connectionMode,
      error: error instanceof Error ? error.message : 'Database connection check failed',
    };
  }
}
