import type { Request, Response, NextFunction } from 'express';
import { getFirebaseAppCheck, getFirebaseAuth } from '../firebaseAdmin.js';
import type { AppConfig } from '../config.js';
import { logger } from '../utils/logger.js';

export interface AuthenticatedUser {
  uid: string;
  email?: string;
}

export interface AuthenticatedRequest extends Request {
  authUser?: AuthenticatedUser;
}

export type TokenVerifierFn = (token: string) => Promise<AuthenticatedUser>;

export function createAuthMiddleware(
  config: AppConfig,
  customTokenVerifier?: TokenVerifierFn
) {
  return async (req: AuthenticatedRequest, res: Response, next: NextFunction): Promise<void> => {
    const authHeader = req.header('authorization') ?? '';
    if (!authHeader.startsWith('Bearer ')) {
      res.status(401).json({
        error: 'UNAUTHORIZED',
        message: 'Missing Bearer authentication token.',
      });
      return;
    }

    const token = authHeader.slice('Bearer '.length).trim();
    if (!token) {
      res.status(401).json({
        error: 'UNAUTHORIZED',
        message: 'Empty Bearer authentication token.',
      });
      return;
    }

    try {
      if (config.requireAppCheck) {
        const appCheckToken = req.header('x-firebase-appcheck');
        if (!appCheckToken) {
          res.status(401).json({
            error: 'APP_CHECK_REQUIRED',
            message: 'Missing X-Firebase-AppCheck token.',
          });
          return;
        }
        await getFirebaseAppCheck(config.firebaseProjectId).verifyToken(appCheckToken);
      }

      if (customTokenVerifier) {
        req.authUser = await customTokenVerifier(token);
      } else {
        const decoded = await getFirebaseAuth(config.firebaseProjectId).verifyIdToken(token, true);
        req.authUser = {
          uid: decoded.uid,
          email: decoded.email,
        };
      }
      next();
    } catch (error) {
      logger.warn('Rejected unauthorized client request', {
        path: req.path,
        reason: error instanceof Error ? error.message : 'Invalid token',
      });
      res.status(401).json({
        error: 'UNAUTHORIZED',
        message: 'Invalid or expired authentication token.',
      });
    }
  };
}
