import { getApps, initializeApp, type App } from 'firebase-admin/app';
import { getAuth, type Auth } from 'firebase-admin/auth';
import { getFirestore, type Firestore } from 'firebase-admin/firestore';
import { getAppCheck, type AppCheck } from 'firebase-admin/app-check';

let cachedApp: App | null = null;

export function getFirebaseAdminApp(projectId: string): App {
  if (cachedApp) return cachedApp;
  const existing = getApps();
  if (existing.length > 0) {
    cachedApp = existing[0]!;
    return cachedApp;
  }
  cachedApp = initializeApp({
    projectId: projectId || undefined,
  });
  return cachedApp;
}

export function getFirebaseAuth(projectId: string): Auth {
  return getAuth(getFirebaseAdminApp(projectId));
}

export function getFirebaseFirestore(projectId: string): Firestore {
  return getFirestore(getFirebaseAdminApp(projectId));
}

export function getFirebaseAppCheck(projectId: string): AppCheck {
  return getAppCheck(getFirebaseAdminApp(projectId));
}
