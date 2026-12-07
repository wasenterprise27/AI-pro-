"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.InMemoryUmeStore = exports.FirestoreUmeStore = void 0;
exports.roundCurrency = roundCurrency;
const types_1 = require("./types");
function makeDefaultWallet(userId, nowMs = Date.now()) {
    return {
        userId,
        availableCredits: 10,
        rewardCredits: 10,
        purchasedCredits: 0,
        lifetimeEarnedCredits: 10,
        lifetimeSpentCredits: 0,
        updatedAtMs: nowMs,
    };
}
function makeDefaultSubscription(userId, nowMs = Date.now()) {
    return {
        userId,
        planTier: 'FREE',
        billingCycle: 'NONE',
        status: 'ACTIVE',
        productId: '',
        autoRenewing: false,
        currentPeriodEndMs: 0,
        lastVerifiedAtMs: nowMs,
        purchaseTokenHash: '',
        priceUsdMonthly: 0,
        trialActive: false,
        paymentIssue: false,
        priorityProcessing: false,
        lastStatusReason: '',
    };
}
function makeEmptyReport(periodType, periodKey, nowMs = Date.now()) {
    return {
        reportId: `${periodType.toLowerCase()}_${periodKey}`,
        periodType,
        periodKey,
        estimatedAdMobRevenueUsd: 0,
        verifiedSubscriptionRevenueUsd: 0,
        verifiedIapRevenueUsd: 0,
        verifiedAffiliateCommissionUsd: 0,
        adImpressions: 0,
        rewardedCompletions: 0,
        subscriptionPurchases: 0,
        inAppPurchases: 0,
        aiCreditsConsumed: 0,
        updatedAtMs: nowMs,
    };
}
class FirestoreUmeStore {
    constructor(db) {
        this.db = db;
    }
    async getConfig() {
        const snap = await this.db.collection('monetization_config').doc('global').get();
        if (!snap.exists) {
            return { ...types_1.DefaultMonetizationConfig };
        }
        const data = snap.data();
        return {
            ...types_1.DefaultMonetizationConfig,
            ...data,
            subscriptionProducts: {
                ...types_1.DefaultMonetizationConfig.subscriptionProducts,
                ...(data.subscriptionProducts ?? {}),
            },
            iapProducts: {
                ...types_1.DefaultMonetizationConfig.iapProducts,
                ...(data.iapProducts ?? {}),
            },
            videoStudioCosts: {
                ...types_1.DefaultVideoStudioCosts,
                ...(data.videoStudioCosts ?? {}),
            },
        };
    }
    async saveConfig(config) {
        await this.db.collection('monetization_config').doc('global').set(config, { merge: true });
    }
    async isAdminUser(uid) {
        const doc = await this.db.collection('admin_users').doc(uid).get();
        return doc.exists;
    }
    async upsertAdminUser(record) {
        await this.db.collection('admin_users').doc(record.userId).set(record, { merge: true });
    }
    async getOrCreateWallet(userId) {
        const ref = this.db.collection('user_wallets').doc(userId);
        const snap = await ref.get();
        if (snap.exists) {
            return snap.data();
        }
        const wallet = makeDefaultWallet(userId);
        await ref.set(wallet);
        return wallet;
    }
    async saveWallet(wallet) {
        await this.db.collection('user_wallets').doc(wallet.userId).set(wallet, { merge: true });
    }
    async recordWalletTransaction(tx) {
        await this.db.collection('wallet_transactions').doc(tx.txId).set(tx);
    }
    async listWalletTransactions(userId, limit = 50) {
        const snap = await this.db
            .collection('wallet_transactions')
            .where('userId', '==', userId)
            .orderBy('createdAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async listAllWalletTransactions(limit = 100) {
        const snap = await this.db
            .collection('wallet_transactions')
            .orderBy('createdAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async getOrCreateSubscription(userId) {
        const ref = this.db.collection('user_subscriptions').doc(userId);
        const snap = await ref.get();
        if (snap.exists) {
            return snap.data();
        }
        const sub = makeDefaultSubscription(userId);
        await ref.set(sub);
        return sub;
    }
    async saveSubscription(sub) {
        await this.db.collection('user_subscriptions').doc(sub.userId).set(sub, { merge: true });
    }
    async listSubscriptions(limit = 100) {
        const snap = await this.db.collection('user_subscriptions').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async saveSubscriptionToken(record) {
        await this.db.collection('subscription_tokens').doc(record.tokenHash).set(record, { merge: true });
    }
    async getSubscriptionToken(tokenHash) {
        if (!tokenHash)
            return null;
        const snap = await this.db.collection('subscription_tokens').doc(tokenHash).get();
        return snap.exists ? snap.data() : null;
    }
    async getLatestSubscriptionTokenForUser(userId) {
        const snap = await this.db
            .collection('subscription_tokens')
            .where('userId', '==', userId)
            .orderBy('updatedAtMs', 'desc')
            .limit(1)
            .get();
        return snap.empty ? null : snap.docs[0].data();
    }
    async createRewardNonce(reward) {
        await this.db.collection('reward_transactions').doc(reward.rewardId).set(reward);
    }
    async getRewardByNonce(nonce) {
        const snap = await this.db
            .collection('reward_transactions')
            .where('nonce', '==', nonce)
            .limit(1)
            .get();
        return snap.empty ? null : snap.docs[0].data();
    }
    async getRewardBySsvTransactionId(ssvTxId) {
        if (!ssvTxId)
            return null;
        const snap = await this.db
            .collection('reward_transactions')
            .where('ssvTransactionId', '==', ssvTxId)
            .limit(1)
            .get();
        return snap.empty ? null : snap.docs[0].data();
    }
    async countVerifiedRewardsForDay(userId, startOfDayMs) {
        const snap = await this.db
            .collection('reward_transactions')
            .where('userId', '==', userId)
            .where('status', '==', 'VERIFIED')
            .where('verifiedAtMs', '>=', startOfDayMs)
            .get();
        return snap.size;
    }
    async saveRewardTransaction(reward) {
        await this.db.collection('reward_transactions').doc(reward.rewardId).set(reward, { merge: true });
    }
    async listRewards(userId, limit = 50) {
        const base = userId
            ? this.db.collection('reward_transactions').where('userId', '==', userId)
            : this.db.collection('reward_transactions');
        const snap = await base.orderBy('createdAtMs', 'desc').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async getPurchaseByTokenHash(tokenHash) {
        const snap = await this.db
            .collection('purchase_transactions')
            .where('purchaseTokenHash', '==', tokenHash)
            .limit(1)
            .get();
        return snap.empty ? null : snap.docs[0].data();
    }
    async savePurchaseTransaction(tx) {
        await this.db.collection('purchase_transactions').doc(tx.txId).set(tx, { merge: true });
    }
    async markPurchaseRevoked(tokenHash, nowMs) {
        if (!tokenHash)
            return;
        const deterministicRef = this.db.collection('purchase_transactions').doc(tokenHash);
        const snap = await deterministicRef.get();
        if (snap.exists) {
            await deterministicRef.set({ verificationStatus: 'REFUNDED_REVOKED', verifiedAtMs: nowMs }, { merge: true });
            return;
        }
        const querySnap = await this.db
            .collection('purchase_transactions')
            .where('purchaseTokenHash', '==', tokenHash)
            .limit(1)
            .get();
        if (!querySnap.empty) {
            await querySnap.docs[0].ref.set({ verificationStatus: 'REFUNDED_REVOKED', verifiedAtMs: nowMs }, { merge: true });
        }
    }
    async listPurchases(userId, limit = 100) {
        const base = userId
            ? this.db.collection('purchase_transactions').where('userId', '==', userId)
            : this.db.collection('purchase_transactions');
        const snap = await base.orderBy('createdAtMs', 'desc').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async saveAdvertisingEvent(event) {
        await this.db.collection('advertising_events').doc(event.eventId).set(event);
    }
    async listAdvertisingEvents(userId, limit = 100) {
        const base = userId
            ? this.db.collection('advertising_events').where('userId', '==', userId)
            : this.db.collection('advertising_events');
        const snap = await base.orderBy('createdAtMs', 'desc').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async saveAffiliateCampaign(campaign) {
        await this.db.collection('affiliate_campaigns').doc(campaign.campaignId).set(campaign, { merge: true });
    }
    async getAffiliateCampaign(campaignId) {
        const snap = await this.db.collection('affiliate_campaigns').doc(campaignId).get();
        return snap.exists ? snap.data() : null;
    }
    async listAffiliateCampaigns(userId, limit = 50) {
        const base = userId
            ? this.db.collection('affiliate_campaigns').where('userId', '==', userId)
            : this.db.collection('affiliate_campaigns');
        const snap = await base.orderBy('updatedAtMs', 'desc').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async saveAffiliateEvent(event) {
        await this.db.collection('affiliate_events').doc(event.eventId).set(event);
    }
    async getDailyUsage(userId, dateKey) {
        const snap = await this.db.collection('usage_daily').doc(`${userId}_${dateKey}`).get();
        return snap.exists ? snap.data() : null;
    }
    async saveDailyUsage(record) {
        await this.db
            .collection('usage_daily')
            .doc(`${record.userId}_${record.dateKey}`)
            .set(record, { merge: true });
    }
    async incrementRevenueReport(periodType, periodKey, deltas) {
        const reportId = `${periodType.toLowerCase()}_${periodKey}`;
        const ref = this.db.collection('revenue_reports').doc(reportId);
        await this.db.runTransaction(async (trx) => {
            const snap = await trx.get(ref);
            const current = snap.exists
                ? snap.data()
                : makeEmptyReport(periodType, periodKey);
            const updated = {
                ...current,
                estimatedAdMobRevenueUsd: roundCurrency(current.estimatedAdMobRevenueUsd + (deltas.estimatedAdMobRevenueUsd ?? 0)),
                verifiedSubscriptionRevenueUsd: roundCurrency(current.verifiedSubscriptionRevenueUsd + (deltas.verifiedSubscriptionRevenueUsd ?? 0)),
                verifiedIapRevenueUsd: roundCurrency(current.verifiedIapRevenueUsd + (deltas.verifiedIapRevenueUsd ?? 0)),
                verifiedAffiliateCommissionUsd: roundCurrency(current.verifiedAffiliateCommissionUsd + (deltas.verifiedAffiliateCommissionUsd ?? 0)),
                adImpressions: current.adImpressions + (deltas.adImpressions ?? 0),
                rewardedCompletions: current.rewardedCompletions + (deltas.rewardedCompletions ?? 0),
                subscriptionPurchases: current.subscriptionPurchases + (deltas.subscriptionPurchases ?? 0),
                inAppPurchases: current.inAppPurchases + (deltas.inAppPurchases ?? 0),
                aiCreditsConsumed: current.aiCreditsConsumed + (deltas.aiCreditsConsumed ?? 0),
                updatedAtMs: Date.now(),
            };
            trx.set(ref, updated);
        });
    }
    async getRevenueReport(periodType, periodKey) {
        const reportId = `${periodType.toLowerCase()}_${periodKey}`;
        const snap = await this.db.collection('revenue_reports').doc(reportId).get();
        return snap.exists ? snap.data() : makeEmptyReport(periodType, periodKey);
    }
    async listRevenueReports(periodType, limit = 30) {
        const base = periodType
            ? this.db.collection('revenue_reports').where('periodType', '==', periodType)
            : this.db.collection('revenue_reports');
        const snap = await base.orderBy('periodKey', 'desc').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async countWallets() {
        const snap = await this.db.collection('user_wallets').count().get();
        return snap.data().count;
    }
    async listWallets(limit = 100) {
        const snap = await this.db
            .collection('user_wallets')
            .orderBy('updatedAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async claimAndCreditRewardTransaction(params) {
        let expiredRewardRef = null;
        let expiredRewardData = null;
        const result = await this.db.runTransaction(async (trx) => {
            const nonceQuery = this.db
                .collection('reward_transactions')
                .where('nonce', '==', params.nonce)
                .limit(1);
            const nonceSnap = await trx.get(nonceQuery);
            if (nonceSnap.empty) {
                throw new types_1.UmeServiceError(404, 'NONCE_NOT_FOUND', 'Reward verification nonce not found.');
            }
            const pendingDoc = nonceSnap.docs[0];
            const pending = pendingDoc.data();
            if (pending.userId !== params.userId) {
                throw new types_1.UmeServiceError(403, 'PERMISSION_DENIED', 'Reward nonce does not belong to this user.');
            }
            if (pending.status !== 'PENDING') {
                throw new types_1.UmeServiceError(409, 'DUPLICATE_REWARD', 'Reward nonce has already been processed.');
            }
            if (params.nowMs - pending.createdAtMs > 10 * 60 * 1000) {
                expiredRewardRef = pendingDoc.ref;
                expiredRewardData = { ...pending, status: 'REJECTED' };
                return null;
            }
            if (params.ssvTransactionId) {
                const ssvSnap = await trx.get(this.db
                    .collection('reward_transactions')
                    .where('ssvTransactionId', '==', params.ssvTransactionId)
                    .limit(1));
                if (!ssvSnap.empty && ssvSnap.docs[0].id !== pending.rewardId) {
                    throw new types_1.UmeServiceError(409, 'DUPLICATE_SSV_TRANSACTION', 'Duplicate AdMob SSV transaction ID.');
                }
            }
            const dailySnap = await trx.get(this.db
                .collection('reward_transactions')
                .where('userId', '==', params.userId)
                .where('status', '==', 'VERIFIED')
                .where('verifiedAtMs', '>=', params.startOfDayMs));
            if (dailySnap.size >= params.dailyCap) {
                throw new types_1.UmeServiceError(429, 'DAILY_REWARD_CAP_REACHED', 'Daily rewarded ad cap exceeded.');
            }
            const walletRef = this.db.collection('user_wallets').doc(params.userId);
            const walletSnap = await trx.get(walletRef);
            const wallet = walletSnap.exists
                ? walletSnap.data()
                : makeDefaultWallet(params.userId, params.nowMs);
            const verifiedReward = {
                ...pending,
                ssvTransactionId: params.ssvTransactionId ?? '',
                adUnitId: params.adUnitId,
                status: 'VERIFIED',
                verificationMethod: params.ssvTransactionId ? 'ADMOB_SSV_ECDSA' : 'SIGNED_NONCE_COMPLETION',
                verifiedAtMs: params.nowMs,
            };
            const updatedWallet = {
                ...wallet,
                availableCredits: wallet.availableCredits + verifiedReward.rewardAmount,
                rewardCredits: wallet.rewardCredits + verifiedReward.rewardAmount,
                lifetimeEarnedCredits: wallet.lifetimeEarnedCredits + verifiedReward.rewardAmount,
                updatedAtMs: params.nowMs,
            };
            const tx = {
                txId: params.txId,
                userId: params.userId,
                type: 'REWARD_CREDIT',
                amountDelta: verifiedReward.rewardAmount,
                creditBucket: 'REWARD',
                balanceAfter: updatedWallet.availableCredits,
                source: 'admob_rewarded_video',
                referenceId: verifiedReward.rewardId,
                createdAtMs: params.nowMs,
            };
            trx.set(pendingDoc.ref, verifiedReward, { merge: true });
            trx.set(walletRef, updatedWallet);
            trx.set(this.db.collection('wallet_transactions').doc(tx.txId), tx);
            return { reward: verifiedReward, wallet: updatedWallet, transaction: tx };
        });
        if (!result) {
            if (expiredRewardRef && expiredRewardData) {
                await expiredRewardRef.set(expiredRewardData, { merge: true });
            }
            throw new types_1.UmeServiceError(410, 'NONCE_EXPIRED', 'Reward nonce expired before completion.');
        }
        return result;
    }
    async creditSsvRewardTransaction(params) {
        return this.db.runTransaction(async (trx) => {
            const ssvSnap = await trx.get(this.db
                .collection('reward_transactions')
                .where('ssvTransactionId', '==', params.ssvTransactionId)
                .limit(1));
            const walletRef = this.db.collection('user_wallets').doc(params.userId);
            const walletSnap = await trx.get(walletRef);
            const wallet = walletSnap.exists
                ? walletSnap.data()
                : makeDefaultWallet(params.userId, params.nowMs);
            if (!ssvSnap.empty) {
                return {
                    duplicate: true,
                    reward: ssvSnap.docs[0].data(),
                    wallet,
                };
            }
            const dailySnap = await trx.get(this.db
                .collection('reward_transactions')
                .where('userId', '==', params.userId)
                .where('status', '==', 'VERIFIED')
                .where('verifiedAtMs', '>=', params.startOfDayMs));
            if (dailySnap.size >= params.dailyCap) {
                throw new types_1.UmeServiceError(429, 'DAILY_REWARD_CAP_REACHED', 'Daily rewarded ad cap exceeded.');
            }
            const reward = {
                rewardId: params.rewardId,
                userId: params.userId,
                nonce: `ssv_${params.ssvTransactionId}`,
                ssvTransactionId: params.ssvTransactionId,
                adUnitId: params.adUnitId,
                rewardAmount: params.rewardAmount,
                status: 'VERIFIED',
                verificationMethod: 'ADMOB_SSV_ECDSA',
                createdAtMs: params.nowMs,
                verifiedAtMs: params.nowMs,
            };
            const updatedWallet = {
                ...wallet,
                availableCredits: wallet.availableCredits + params.rewardAmount,
                rewardCredits: wallet.rewardCredits + params.rewardAmount,
                lifetimeEarnedCredits: wallet.lifetimeEarnedCredits + params.rewardAmount,
                updatedAtMs: params.nowMs,
            };
            trx.set(this.db.collection('reward_transactions').doc(reward.rewardId), reward);
            trx.set(walletRef, updatedWallet);
            trx.set(this.db.collection('wallet_transactions').doc(params.txId), {
                txId: params.txId,
                userId: params.userId,
                type: 'REWARD_CREDIT',
                amountDelta: params.rewardAmount,
                creditBucket: 'REWARD',
                balanceAfter: updatedWallet.availableCredits,
                source: 'admob_ssv_callback',
                referenceId: reward.rewardId,
                createdAtMs: params.nowMs,
            });
            return { duplicate: false, reward, wallet: updatedWallet };
        });
    }
    async recordPlayPurchaseTransaction(params) {
        return this.db.runTransaction(async (trx) => {
            const deterministicRef = this.db.collection('purchase_transactions').doc(params.tokenHash);
            const deterministicSnap = await trx.get(deterministicRef);
            if (deterministicSnap.exists) {
                throw new types_1.UmeServiceError(409, 'DUPLICATE_PURCHASE', 'Purchase token has already been verified and recorded.');
            }
            const legacyQuerySnap = await trx.get(this.db
                .collection('purchase_transactions')
                .where('purchaseTokenHash', '==', params.tokenHash)
                .limit(1));
            if (!legacyQuerySnap.empty) {
                throw new types_1.UmeServiceError(409, 'DUPLICATE_PURCHASE', 'Purchase token has already been verified and recorded.');
            }
            const walletRef = this.db.collection('user_wallets').doc(params.userId);
            const walletSnap = await trx.get(walletRef);
            const wallet = walletSnap.exists
                ? walletSnap.data()
                : makeDefaultWallet(params.userId, params.nowMs);
            const subRef = this.db.collection('user_subscriptions').doc(params.userId);
            const subSnap = await trx.get(subRef);
            const existingSub = subSnap.exists
                ? subSnap.data()
                : makeDefaultSubscription(params.userId, params.nowMs);
            const updatedWallet = {
                ...wallet,
                availableCredits: wallet.availableCredits + params.purchase.creditsGranted,
                purchasedCredits: wallet.purchasedCredits + params.purchase.creditsGranted,
                lifetimeEarnedCredits: wallet.lifetimeEarnedCredits + params.purchase.creditsGranted,
                updatedAtMs: params.nowMs,
            };
            const nextSubscription = params.subscriptionUpdate ?? existingSub;
            trx.set(deterministicRef, params.purchase);
            trx.set(walletRef, updatedWallet);
            trx.set(this.db.collection('wallet_transactions').doc(params.txId), {
                txId: params.txId,
                userId: params.userId,
                type: 'PURCHASE_CREDIT',
                amountDelta: params.purchase.creditsGranted,
                creditBucket: 'PURCHASED',
                balanceAfter: updatedWallet.availableCredits,
                source: `play_${params.purchase.productType.toLowerCase()}_${params.purchase.productId}`,
                referenceId: params.purchase.txId,
                createdAtMs: params.nowMs,
            });
            if (params.subscriptionUpdate) {
                trx.set(subRef, params.subscriptionUpdate, { merge: true });
            }
            else if (!subSnap.exists) {
                trx.set(subRef, existingSub);
            }
            return {
                purchase: params.purchase,
                wallet: updatedWallet,
                subscription: nextSubscription,
            };
        });
    }
    async consumeAiUsageTransaction(params) {
        return this.db.runTransaction(async (trx) => {
            const walletRef = this.db.collection('user_wallets').doc(params.userId);
            const usageRef = this.db.collection('usage_daily').doc(`${params.userId}_${params.dateKey}`);
            const [walletSnap, usageSnap] = await Promise.all([trx.get(walletRef), trx.get(usageRef)]);
            const wallet = walletSnap.exists
                ? walletSnap.data()
                : makeDefaultWallet(params.userId, params.nowMs);
            const usage = usageSnap.exists ? usageSnap.data() : null;
            const usedToday = usage?.generationsUsed ?? 0;
            if (!walletSnap.exists) {
                trx.set(walletRef, wallet);
            }
            if (usedToday >= params.dailyLimit) {
                return {
                    allowed: false,
                    remainingToday: 0,
                    dailyLimit: params.dailyLimit,
                    wallet,
                    planTier: params.planTier,
                    reason: `Daily ${params.planTier} limit (${params.dailyLimit}) reached. Upgrade your plan or retry tomorrow.`,
                };
            }
            if (wallet.availableCredits < params.creditCost) {
                return {
                    allowed: false,
                    remainingToday: Math.max(0, params.dailyLimit - usedToday),
                    dailyLimit: params.dailyLimit,
                    wallet,
                    planTier: params.planTier,
                    reason: `Insufficient credits (${wallet.availableCredits} available, ${params.creditCost} needed). Watch a rewarded ad or top up credits.`,
                };
            }
            const rewardDebit = Math.min(wallet.rewardCredits, params.creditCost);
            const purchasedDebit = params.creditCost - rewardDebit;
            const updatedWallet = {
                ...wallet,
                availableCredits: wallet.availableCredits - params.creditCost,
                rewardCredits: wallet.rewardCredits - rewardDebit,
                purchasedCredits: wallet.purchasedCredits - purchasedDebit,
                lifetimeSpentCredits: wallet.lifetimeSpentCredits + params.creditCost,
                updatedAtMs: params.nowMs,
            };
            const creditBucket = rewardDebit > 0 && purchasedDebit > 0
                ? 'MIXED'
                : rewardDebit > 0
                    ? 'REWARD'
                    : 'PURCHASED';
            trx.set(walletRef, updatedWallet);
            trx.set(this.db.collection('wallet_transactions').doc(params.txId), {
                txId: params.txId,
                userId: params.userId,
                type: 'USAGE_DEBIT',
                amountDelta: -params.creditCost,
                creditBucket,
                balanceAfter: updatedWallet.availableCredits,
                source: params.featureType,
                referenceId: `use_${params.dateKey}_${usedToday + 1}`,
                createdAtMs: params.nowMs,
            });
            trx.set(usageRef, {
                userId: params.userId,
                dateKey: params.dateKey,
                generationsUsed: usedToday + 1,
                lastFeatureType: params.featureType,
                updatedAtMs: params.nowMs,
            }, { merge: true });
            return {
                allowed: true,
                remainingToday: Math.max(0, params.dailyLimit - (usedToday + 1)),
                dailyLimit: params.dailyLimit,
                wallet: updatedWallet,
                planTier: params.planTier,
                reason: 'Approved',
            };
        });
    }
    async getDailyVideoUsageCount(userId, dateKey) {
        const snap = await this.db.collection('usage_daily').doc(`${userId}_${dateKey}`).get();
        if (!snap.exists)
            return 0;
        const data = snap.data();
        return data?.videoGenerationsUsed ?? 0;
    }
    async reserveCreditsForJob(params) {
        return this.db.runTransaction(async (trx) => {
            const idemDocId = `${params.userId}_${params.idempotencyKey}`;
            const existingByIdem = await trx.get(this.db.collection('video_credit_reservations').doc(idemDocId));
            const walletRef = this.db.collection('user_wallets').doc(params.userId);
            const usageRef = this.db.collection('usage_daily').doc(`${params.userId}_${params.dateKey}`);
            const [walletSnap, usageSnap] = await Promise.all([trx.get(walletRef), trx.get(usageRef)]);
            const wallet = walletSnap.exists
                ? walletSnap.data()
                : makeDefaultWallet(params.userId, params.nowMs);
            if (existingByIdem.exists) {
                return {
                    reservation: existingByIdem.data(),
                    wallet,
                    alreadyExisted: true,
                };
            }
            if (!walletSnap.exists) {
                trx.set(walletRef, wallet);
            }
            const usageData = usageSnap.exists
                ? usageSnap.data()
                : null;
            const usedVideosToday = usageData?.videoGenerationsUsed ?? 0;
            if (params.dailyVideoLimit <= 0 || usedVideosToday >= params.dailyVideoLimit) {
                throw new types_1.UmeServiceError(429, 'DAILY_VIDEO_LIMIT_REACHED', `Daily ${params.planTier} video generation limit (${params.dailyVideoLimit}) reached.`);
            }
            if (wallet.availableCredits < params.creditCost) {
                throw new types_1.UmeServiceError(402, 'INSUFFICIENT_CREDITS', `Insufficient credits (${wallet.availableCredits} available, ${params.creditCost} required). Watch a rewarded ad or purchase a credit pack.`);
            }
            const rewardDeducted = Math.min(wallet.rewardCredits, params.creditCost);
            const purchasedDeducted = params.creditCost - rewardDeducted;
            const updatedWallet = {
                ...wallet,
                availableCredits: wallet.availableCredits - params.creditCost,
                rewardCredits: wallet.rewardCredits - rewardDeducted,
                purchasedCredits: wallet.purchasedCredits - purchasedDeducted,
                lifetimeSpentCredits: wallet.lifetimeSpentCredits + params.creditCost,
                updatedAtMs: params.nowMs,
            };
            const reservation = {
                reservationId: idemDocId,
                userId: params.userId,
                jobId: params.jobId,
                idempotencyKey: params.idempotencyKey,
                featureType: params.featureType,
                dateKey: params.dateKey,
                creditCost: params.creditCost,
                rewardDeducted,
                purchasedDeducted,
                status: params.creditCost === 0 ? 'SETTLED' : 'RESERVED',
                reason: 'Reserved prior to video/media processing',
                createdAtMs: params.nowMs,
                resolvedAtMs: params.creditCost === 0 ? params.nowMs : 0,
            };
            const bucket = rewardDeducted > 0 && purchasedDeducted > 0
                ? 'MIXED'
                : rewardDeducted > 0
                    ? 'REWARD'
                    : 'PURCHASED';
            trx.set(walletRef, updatedWallet);
            trx.set(this.db.collection('video_credit_reservations').doc(idemDocId), reservation);
            trx.set(usageRef, {
                userId: params.userId,
                dateKey: params.dateKey,
                generationsUsed: usageData?.generationsUsed ?? 0,
                videoGenerationsUsed: usedVideosToday + 1,
                lastFeatureType: params.featureType,
                updatedAtMs: params.nowMs,
            }, { merge: true });
            if (params.creditCost > 0) {
                trx.set(this.db.collection('wallet_transactions').doc(params.txId), {
                    txId: params.txId,
                    userId: params.userId,
                    type: 'CREDIT_RESERVATION',
                    amountDelta: -params.creditCost,
                    creditBucket: bucket,
                    balanceAfter: updatedWallet.availableCredits,
                    source: params.featureType,
                    referenceId: params.jobId,
                    createdAtMs: params.nowMs,
                });
            }
            return {
                reservation,
                wallet: updatedWallet,
                alreadyExisted: false,
            };
        });
    }
    async settleCreditReservation(params) {
        return this.db.runTransaction(async (trx) => {
            const ref = this.db.collection('video_credit_reservations').doc(params.reservationId);
            const snap = await trx.get(ref);
            if (!snap.exists) {
                throw new types_1.UmeServiceError(404, 'RESERVATION_NOT_FOUND', 'Credit reservation not found.');
            }
            const res = snap.data();
            if (res.userId !== params.userId) {
                throw new types_1.UmeServiceError(403, 'PERMISSION_DENIED', 'Reservation belongs to another user.');
            }
            if (res.status !== 'RESERVED') {
                return res;
            }
            const settled = {
                ...res,
                status: 'SETTLED',
                reason: 'Completed and settled',
                resolvedAtMs: params.nowMs,
            };
            trx.set(ref, settled, { merge: true });
            const walletSnap = await trx.get(this.db.collection('user_wallets').doc(params.userId));
            const balanceAfter = walletSnap.exists
                ? walletSnap.data().availableCredits
                : 0;
            if (res.creditCost > 0) {
                trx.set(this.db.collection('wallet_transactions').doc(params.txId), {
                    txId: params.txId,
                    userId: params.userId,
                    type: 'CREDIT_SETTLEMENT',
                    amountDelta: 0,
                    creditBucket: res.rewardDeducted > 0 && res.purchasedDeducted > 0
                        ? 'MIXED'
                        : res.rewardDeducted > 0
                            ? 'REWARD'
                            : 'PURCHASED',
                    balanceAfter,
                    source: res.featureType,
                    referenceId: res.jobId,
                    createdAtMs: params.nowMs,
                });
            }
            return settled;
        });
    }
    async refundCreditReservation(params) {
        return this.db.runTransaction(async (trx) => {
            const ref = this.db.collection('video_credit_reservations').doc(params.reservationId);
            const walletRef = this.db.collection('user_wallets').doc(params.userId);
            const [resSnap, walletSnap] = await Promise.all([trx.get(ref), trx.get(walletRef)]);
            if (!resSnap.exists) {
                throw new types_1.UmeServiceError(404, 'RESERVATION_NOT_FOUND', 'Credit reservation not found.');
            }
            const res = resSnap.data();
            if (res.userId !== params.userId) {
                throw new types_1.UmeServiceError(403, 'PERMISSION_DENIED', 'Reservation belongs to another user.');
            }
            const wallet = walletSnap.exists
                ? walletSnap.data()
                : makeDefaultWallet(params.userId, params.nowMs);
            if (res.status === 'REFUNDED') {
                return { reservation: res, wallet };
            }
            const updatedWallet = {
                ...wallet,
                availableCredits: wallet.availableCredits + res.creditCost,
                rewardCredits: wallet.rewardCredits + res.rewardDeducted,
                purchasedCredits: wallet.purchasedCredits + res.purchasedDeducted,
                lifetimeSpentCredits: Math.max(0, wallet.lifetimeSpentCredits - res.creditCost),
                updatedAtMs: params.nowMs,
            };
            const refunded = {
                ...res,
                status: 'REFUNDED',
                reason: params.reason.slice(0, 240),
                resolvedAtMs: params.nowMs,
            };
            const usageRef = this.db.collection('usage_daily').doc(`${params.userId}_${res.dateKey}`);
            const usageSnap = await trx.get(usageRef);
            if (usageSnap.exists) {
                const usageData = usageSnap.data();
                const currentVideos = usageData.videoGenerationsUsed ?? 0;
                if (currentVideos > 0) {
                    trx.set(usageRef, { videoGenerationsUsed: currentVideos - 1, updatedAtMs: params.nowMs }, { merge: true });
                }
            }
            trx.set(walletRef, updatedWallet);
            trx.set(ref, refunded, { merge: true });
            if (res.creditCost > 0) {
                trx.set(this.db.collection('wallet_transactions').doc(params.txId), {
                    txId: params.txId,
                    userId: params.userId,
                    type: 'CREDIT_REFUND',
                    amountDelta: res.creditCost,
                    creditBucket: res.rewardDeducted > 0 && res.purchasedDeducted > 0
                        ? 'MIXED'
                        : res.rewardDeducted > 0
                            ? 'REWARD'
                            : 'PURCHASED',
                    balanceAfter: updatedWallet.availableCredits,
                    source: `refund:${res.featureType}`,
                    referenceId: res.jobId,
                    createdAtMs: params.nowMs,
                });
            }
            return { reservation: refunded, wallet: updatedWallet };
        });
    }
}
exports.FirestoreUmeStore = FirestoreUmeStore;
class InMemoryUmeStore {
    constructor() {
        this.config = {
            ...types_1.DefaultMonetizationConfig,
            subscriptionProducts: { ...types_1.DefaultMonetizationConfig.subscriptionProducts },
            iapProducts: { ...types_1.DefaultMonetizationConfig.iapProducts },
            videoStudioCosts: { ...types_1.DefaultVideoStudioCosts },
        };
        this.reservations = new Map();
        this.dailyVideoUsage = new Map();
        this.admins = new Map();
        this.wallets = new Map();
        this.walletTxs = new Map();
        this.subscriptions = new Map();
        this.subscriptionTokens = new Map();
        this.rewards = new Map();
        this.purchases = new Map();
        this.adEvents = new Map();
        this.affiliateCampaigns = new Map();
        this.affiliateEvents = new Map();
        this.dailyUsage = new Map();
        this.reports = new Map();
    }
    async getConfig() {
        return structuredClone(this.config);
    }
    async saveConfig(config) {
        this.config = structuredClone(config);
    }
    async isAdminUser(uid) {
        return this.admins.has(uid);
    }
    async upsertAdminUser(record) {
        this.admins.set(record.userId, { ...record });
    }
    async getOrCreateWallet(userId) {
        const existing = this.wallets.get(userId);
        if (existing)
            return { ...existing };
        const created = makeDefaultWallet(userId);
        this.wallets.set(userId, created);
        return { ...created };
    }
    async saveWallet(wallet) {
        this.wallets.set(wallet.userId, { ...wallet });
    }
    async recordWalletTransaction(tx) {
        this.walletTxs.set(tx.txId, { ...tx });
    }
    async listWalletTransactions(userId, limit = 50) {
        return Array.from(this.walletTxs.values())
            .filter((t) => t.userId === userId)
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit);
    }
    async listAllWalletTransactions(limit = 100) {
        return Array.from(this.walletTxs.values())
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit);
    }
    async getOrCreateSubscription(userId) {
        const existing = this.subscriptions.get(userId);
        if (existing)
            return { ...existing };
        const created = makeDefaultSubscription(userId);
        this.subscriptions.set(userId, created);
        return { ...created };
    }
    async saveSubscription(sub) {
        this.subscriptions.set(sub.userId, { ...sub });
    }
    async listSubscriptions(limit = 100) {
        return Array.from(this.subscriptions.values()).slice(0, limit);
    }
    async saveSubscriptionToken(record) {
        this.subscriptionTokens.set(record.tokenHash, { ...record });
    }
    async getSubscriptionToken(tokenHash) {
        const rec = this.subscriptionTokens.get(tokenHash);
        return rec ? { ...rec } : null;
    }
    async getLatestSubscriptionTokenForUser(userId) {
        const matches = Array.from(this.subscriptionTokens.values())
            .filter((t) => t.userId === userId)
            .sort((a, b) => b.updatedAtMs - a.updatedAtMs);
        return matches[0] ? { ...matches[0] } : null;
    }
    async createRewardNonce(reward) {
        this.rewards.set(reward.rewardId, { ...reward });
    }
    async getRewardByNonce(nonce) {
        for (const r of this.rewards.values()) {
            if (r.nonce === nonce)
                return { ...r };
        }
        return null;
    }
    async getRewardBySsvTransactionId(ssvTxId) {
        if (!ssvTxId)
            return null;
        for (const r of this.rewards.values()) {
            if (r.ssvTransactionId === ssvTxId)
                return { ...r };
        }
        return null;
    }
    async countVerifiedRewardsForDay(userId, startOfDayMs) {
        let count = 0;
        for (const r of this.rewards.values()) {
            if (r.userId === userId && r.status === 'VERIFIED' && r.verifiedAtMs >= startOfDayMs) {
                count++;
            }
        }
        return count;
    }
    async saveRewardTransaction(reward) {
        this.rewards.set(reward.rewardId, { ...reward });
    }
    async listRewards(userId, limit = 50) {
        return Array.from(this.rewards.values())
            .filter((r) => !userId || r.userId === userId)
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit);
    }
    async getPurchaseByTokenHash(tokenHash) {
        for (const p of this.purchases.values()) {
            if (p.purchaseTokenHash === tokenHash)
                return { ...p };
        }
        return null;
    }
    async savePurchaseTransaction(tx) {
        this.purchases.set(tx.txId, { ...tx });
    }
    async markPurchaseRevoked(tokenHash, nowMs) {
        if (!tokenHash)
            return;
        const direct = this.purchases.get(tokenHash);
        if (direct) {
            this.purchases.set(tokenHash, {
                ...direct,
                verificationStatus: 'REFUNDED_REVOKED',
                verifiedAtMs: nowMs,
            });
            return;
        }
        for (const [k, p] of this.purchases.entries()) {
            if (p.purchaseTokenHash === tokenHash) {
                this.purchases.set(k, {
                    ...p,
                    verificationStatus: 'REFUNDED_REVOKED',
                    verifiedAtMs: nowMs,
                });
            }
        }
    }
    async listPurchases(userId, limit = 100) {
        return Array.from(this.purchases.values())
            .filter((p) => !userId || p.userId === userId)
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit);
    }
    async saveAdvertisingEvent(event) {
        this.adEvents.set(event.eventId, { ...event });
    }
    async listAdvertisingEvents(userId, limit = 100) {
        return Array.from(this.adEvents.values())
            .filter((e) => !userId || e.userId === userId)
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit);
    }
    async saveAffiliateCampaign(campaign) {
        this.affiliateCampaigns.set(campaign.campaignId, { ...campaign });
    }
    async getAffiliateCampaign(campaignId) {
        const c = this.affiliateCampaigns.get(campaignId);
        return c ? { ...c } : null;
    }
    async listAffiliateCampaigns(userId, limit = 50) {
        return Array.from(this.affiliateCampaigns.values())
            .filter((c) => !userId || c.userId === userId)
            .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
            .slice(0, limit);
    }
    async saveAffiliateEvent(event) {
        this.affiliateEvents.set(event.eventId, { ...event });
    }
    async getDailyUsage(userId, dateKey) {
        return this.dailyUsage.get(`${userId}_${dateKey}`) ?? null;
    }
    async saveDailyUsage(record) {
        this.dailyUsage.set(`${record.userId}_${record.dateKey}`, { ...record });
    }
    async incrementRevenueReport(periodType, periodKey, deltas) {
        const reportId = `${periodType.toLowerCase()}_${periodKey}`;
        const current = this.reports.get(reportId) ?? makeEmptyReport(periodType, periodKey);
        this.reports.set(reportId, {
            ...current,
            estimatedAdMobRevenueUsd: roundCurrency(current.estimatedAdMobRevenueUsd + (deltas.estimatedAdMobRevenueUsd ?? 0)),
            verifiedSubscriptionRevenueUsd: roundCurrency(current.verifiedSubscriptionRevenueUsd + (deltas.verifiedSubscriptionRevenueUsd ?? 0)),
            verifiedIapRevenueUsd: roundCurrency(current.verifiedIapRevenueUsd + (deltas.verifiedIapRevenueUsd ?? 0)),
            verifiedAffiliateCommissionUsd: roundCurrency(current.verifiedAffiliateCommissionUsd + (deltas.verifiedAffiliateCommissionUsd ?? 0)),
            adImpressions: current.adImpressions + (deltas.adImpressions ?? 0),
            rewardedCompletions: current.rewardedCompletions + (deltas.rewardedCompletions ?? 0),
            subscriptionPurchases: current.subscriptionPurchases + (deltas.subscriptionPurchases ?? 0),
            inAppPurchases: current.inAppPurchases + (deltas.inAppPurchases ?? 0),
            aiCreditsConsumed: current.aiCreditsConsumed + (deltas.aiCreditsConsumed ?? 0),
            updatedAtMs: Date.now(),
        });
    }
    async getRevenueReport(periodType, periodKey) {
        const reportId = `${periodType.toLowerCase()}_${periodKey}`;
        return this.reports.get(reportId) ?? makeEmptyReport(periodType, periodKey);
    }
    async listRevenueReports(periodType, limit = 30) {
        return Array.from(this.reports.values())
            .filter((r) => !periodType || r.periodType === periodType)
            .sort((a, b) => b.periodKey.localeCompare(a.periodKey))
            .slice(0, limit);
    }
    async countWallets() {
        return this.wallets.size;
    }
    async listWallets(limit = 100) {
        return Array.from(this.wallets.values())
            .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
            .slice(0, limit);
    }
    async claimAndCreditRewardTransaction(params) {
        let pending;
        for (const r of this.rewards.values()) {
            if (r.nonce === params.nonce) {
                pending = r;
                break;
            }
        }
        if (!pending) {
            throw new types_1.UmeServiceError(404, 'NONCE_NOT_FOUND', 'Reward verification nonce not found.');
        }
        if (pending.userId !== params.userId) {
            throw new types_1.UmeServiceError(403, 'PERMISSION_DENIED', 'Reward nonce does not belong to this user.');
        }
        if (pending.status !== 'PENDING') {
            throw new types_1.UmeServiceError(409, 'DUPLICATE_REWARD', 'Reward nonce has already been processed.');
        }
        if (params.nowMs - pending.createdAtMs > 10 * 60 * 1000) {
            this.rewards.set(pending.rewardId, { ...pending, status: 'REJECTED' });
            throw new types_1.UmeServiceError(410, 'NONCE_EXPIRED', 'Reward nonce expired before completion.');
        }
        if (params.ssvTransactionId) {
            for (const r of this.rewards.values()) {
                if (r.ssvTransactionId === params.ssvTransactionId && r.rewardId !== pending.rewardId) {
                    throw new types_1.UmeServiceError(409, 'DUPLICATE_SSV_TRANSACTION', 'Duplicate AdMob SSV transaction ID.');
                }
            }
        }
        let todayCount = 0;
        for (const r of this.rewards.values()) {
            if (r.userId === params.userId && r.status === 'VERIFIED' && r.verifiedAtMs >= params.startOfDayMs) {
                todayCount++;
            }
        }
        if (todayCount >= params.dailyCap) {
            throw new types_1.UmeServiceError(429, 'DAILY_REWARD_CAP_REACHED', 'Daily rewarded ad cap exceeded.');
        }
        const existingWallet = this.wallets.get(params.userId) ?? makeDefaultWallet(params.userId, params.nowMs);
        const verifiedReward = {
            ...pending,
            ssvTransactionId: params.ssvTransactionId ?? '',
            adUnitId: params.adUnitId,
            status: 'VERIFIED',
            verificationMethod: params.ssvTransactionId ? 'ADMOB_SSV_ECDSA' : 'SIGNED_NONCE_COMPLETION',
            verifiedAtMs: params.nowMs,
        };
        const updatedWallet = {
            ...existingWallet,
            availableCredits: existingWallet.availableCredits + verifiedReward.rewardAmount,
            rewardCredits: existingWallet.rewardCredits + verifiedReward.rewardAmount,
            lifetimeEarnedCredits: existingWallet.lifetimeEarnedCredits + verifiedReward.rewardAmount,
            updatedAtMs: params.nowMs,
        };
        const tx = {
            txId: params.txId,
            userId: params.userId,
            type: 'REWARD_CREDIT',
            amountDelta: verifiedReward.rewardAmount,
            creditBucket: 'REWARD',
            balanceAfter: updatedWallet.availableCredits,
            source: 'admob_rewarded_video',
            referenceId: verifiedReward.rewardId,
            createdAtMs: params.nowMs,
        };
        this.rewards.set(verifiedReward.rewardId, verifiedReward);
        this.wallets.set(params.userId, updatedWallet);
        this.walletTxs.set(tx.txId, tx);
        return { reward: { ...verifiedReward }, wallet: { ...updatedWallet }, transaction: { ...tx } };
    }
    async creditSsvRewardTransaction(params) {
        const existingWallet = this.wallets.get(params.userId) ?? makeDefaultWallet(params.userId, params.nowMs);
        for (const r of this.rewards.values()) {
            if (r.ssvTransactionId === params.ssvTransactionId) {
                return { duplicate: true, reward: { ...r }, wallet: { ...existingWallet } };
            }
        }
        let todayCount = 0;
        for (const r of this.rewards.values()) {
            if (r.userId === params.userId && r.status === 'VERIFIED' && r.verifiedAtMs >= params.startOfDayMs) {
                todayCount++;
            }
        }
        if (todayCount >= params.dailyCap) {
            throw new types_1.UmeServiceError(429, 'DAILY_REWARD_CAP_REACHED', 'Daily rewarded ad cap exceeded.');
        }
        const reward = {
            rewardId: params.rewardId,
            userId: params.userId,
            nonce: `ssv_${params.ssvTransactionId}`,
            ssvTransactionId: params.ssvTransactionId,
            adUnitId: params.adUnitId,
            rewardAmount: params.rewardAmount,
            status: 'VERIFIED',
            verificationMethod: 'ADMOB_SSV_ECDSA',
            createdAtMs: params.nowMs,
            verifiedAtMs: params.nowMs,
        };
        const updatedWallet = {
            ...existingWallet,
            availableCredits: existingWallet.availableCredits + params.rewardAmount,
            rewardCredits: existingWallet.rewardCredits + params.rewardAmount,
            lifetimeEarnedCredits: existingWallet.lifetimeEarnedCredits + params.rewardAmount,
            updatedAtMs: params.nowMs,
        };
        this.rewards.set(reward.rewardId, reward);
        this.wallets.set(params.userId, updatedWallet);
        this.walletTxs.set(params.txId, {
            txId: params.txId,
            userId: params.userId,
            type: 'REWARD_CREDIT',
            amountDelta: params.rewardAmount,
            creditBucket: 'REWARD',
            balanceAfter: updatedWallet.availableCredits,
            source: 'admob_ssv_callback',
            referenceId: reward.rewardId,
            createdAtMs: params.nowMs,
        });
        return { duplicate: false, reward: { ...reward }, wallet: { ...updatedWallet } };
    }
    async recordPlayPurchaseTransaction(params) {
        for (const p of this.purchases.values()) {
            if (p.purchaseTokenHash === params.tokenHash) {
                throw new types_1.UmeServiceError(409, 'DUPLICATE_PURCHASE', 'Purchase token has already been verified and recorded.');
            }
        }
        const existingWallet = this.wallets.get(params.userId) ?? makeDefaultWallet(params.userId, params.nowMs);
        const existingSub = this.subscriptions.get(params.userId) ?? makeDefaultSubscription(params.userId, params.nowMs);
        const updatedWallet = {
            ...existingWallet,
            availableCredits: existingWallet.availableCredits + params.purchase.creditsGranted,
            purchasedCredits: existingWallet.purchasedCredits + params.purchase.creditsGranted,
            lifetimeEarnedCredits: existingWallet.lifetimeEarnedCredits + params.purchase.creditsGranted,
            updatedAtMs: params.nowMs,
        };
        const nextSub = params.subscriptionUpdate
            ? { ...params.subscriptionUpdate }
            : { ...existingSub };
        this.purchases.set(params.tokenHash, { ...params.purchase });
        this.wallets.set(params.userId, updatedWallet);
        this.subscriptions.set(params.userId, nextSub);
        this.walletTxs.set(params.txId, {
            txId: params.txId,
            userId: params.userId,
            type: 'PURCHASE_CREDIT',
            amountDelta: params.purchase.creditsGranted,
            creditBucket: 'PURCHASED',
            balanceAfter: updatedWallet.availableCredits,
            source: `play_${params.purchase.productType.toLowerCase()}_${params.purchase.productId}`,
            referenceId: params.purchase.txId,
            createdAtMs: params.nowMs,
        });
        return {
            purchase: { ...params.purchase },
            wallet: { ...updatedWallet },
            subscription: { ...nextSub },
        };
    }
    async consumeAiUsageTransaction(params) {
        const wallet = this.wallets.get(params.userId) ?? makeDefaultWallet(params.userId, params.nowMs);
        if (!this.wallets.has(params.userId)) {
            this.wallets.set(params.userId, wallet);
        }
        const usageKey = `${params.userId}_${params.dateKey}`;
        const usedToday = this.dailyUsage.get(usageKey)?.generationsUsed ?? 0;
        if (usedToday >= params.dailyLimit) {
            return {
                allowed: false,
                remainingToday: 0,
                dailyLimit: params.dailyLimit,
                wallet: { ...wallet },
                planTier: params.planTier,
                reason: `Daily ${params.planTier} limit (${params.dailyLimit}) reached. Upgrade your plan or retry tomorrow.`,
            };
        }
        if (wallet.availableCredits < params.creditCost) {
            return {
                allowed: false,
                remainingToday: Math.max(0, params.dailyLimit - usedToday),
                dailyLimit: params.dailyLimit,
                wallet: { ...wallet },
                planTier: params.planTier,
                reason: `Insufficient credits (${wallet.availableCredits} available, ${params.creditCost} needed). Watch a rewarded ad or top up credits.`,
            };
        }
        const rewardDebit = Math.min(wallet.rewardCredits, params.creditCost);
        const purchasedDebit = params.creditCost - rewardDebit;
        const updatedWallet = {
            ...wallet,
            availableCredits: wallet.availableCredits - params.creditCost,
            rewardCredits: wallet.rewardCredits - rewardDebit,
            purchasedCredits: wallet.purchasedCredits - purchasedDebit,
            lifetimeSpentCredits: wallet.lifetimeSpentCredits + params.creditCost,
            updatedAtMs: params.nowMs,
        };
        const creditBucket = rewardDebit > 0 && purchasedDebit > 0
            ? 'MIXED'
            : rewardDebit > 0
                ? 'REWARD'
                : 'PURCHASED';
        this.wallets.set(params.userId, updatedWallet);
        this.walletTxs.set(params.txId, {
            txId: params.txId,
            userId: params.userId,
            type: 'USAGE_DEBIT',
            amountDelta: -params.creditCost,
            creditBucket,
            balanceAfter: updatedWallet.availableCredits,
            source: params.featureType,
            referenceId: `use_${params.dateKey}_${usedToday + 1}`,
            createdAtMs: params.nowMs,
        });
        this.dailyUsage.set(usageKey, {
            userId: params.userId,
            dateKey: params.dateKey,
            generationsUsed: usedToday + 1,
            lastFeatureType: params.featureType,
            updatedAtMs: params.nowMs,
        });
        return {
            allowed: true,
            remainingToday: Math.max(0, params.dailyLimit - (usedToday + 1)),
            dailyLimit: params.dailyLimit,
            wallet: { ...updatedWallet },
            planTier: params.planTier,
            reason: 'Approved',
        };
    }
    async getDailyVideoUsageCount(userId, dateKey) {
        return this.dailyVideoUsage.get(`${userId}_${dateKey}`) ?? 0;
    }
    async reserveCreditsForJob(params) {
        const idemDocId = `${params.userId}_${params.idempotencyKey}`;
        const existing = this.reservations.get(idemDocId);
        const wallet = this.wallets.get(params.userId) ?? makeDefaultWallet(params.userId, params.nowMs);
        if (!this.wallets.has(params.userId)) {
            this.wallets.set(params.userId, wallet);
        }
        if (existing) {
            return { reservation: { ...existing }, wallet: { ...wallet }, alreadyExisted: true };
        }
        const usageKey = `${params.userId}_${params.dateKey}`;
        const usedVideosToday = this.dailyVideoUsage.get(usageKey) ?? 0;
        if (params.dailyVideoLimit <= 0 || usedVideosToday >= params.dailyVideoLimit) {
            throw new types_1.UmeServiceError(429, 'DAILY_VIDEO_LIMIT_REACHED', `Daily ${params.planTier} video generation limit (${params.dailyVideoLimit}) reached.`);
        }
        if (wallet.availableCredits < params.creditCost) {
            throw new types_1.UmeServiceError(402, 'INSUFFICIENT_CREDITS', `Insufficient credits (${wallet.availableCredits} available, ${params.creditCost} required). Watch a rewarded ad or purchase a credit pack.`);
        }
        const rewardDeducted = Math.min(wallet.rewardCredits, params.creditCost);
        const purchasedDeducted = params.creditCost - rewardDeducted;
        const updatedWallet = {
            ...wallet,
            availableCredits: wallet.availableCredits - params.creditCost,
            rewardCredits: wallet.rewardCredits - rewardDeducted,
            purchasedCredits: wallet.purchasedCredits - purchasedDeducted,
            lifetimeSpentCredits: wallet.lifetimeSpentCredits + params.creditCost,
            updatedAtMs: params.nowMs,
        };
        const reservation = {
            reservationId: idemDocId,
            userId: params.userId,
            jobId: params.jobId,
            idempotencyKey: params.idempotencyKey,
            featureType: params.featureType,
            dateKey: params.dateKey,
            creditCost: params.creditCost,
            rewardDeducted,
            purchasedDeducted,
            status: params.creditCost === 0 ? 'SETTLED' : 'RESERVED',
            reason: 'Reserved prior to video/media processing',
            createdAtMs: params.nowMs,
            resolvedAtMs: params.creditCost === 0 ? params.nowMs : 0,
        };
        this.wallets.set(params.userId, updatedWallet);
        this.reservations.set(idemDocId, reservation);
        this.dailyVideoUsage.set(usageKey, usedVideosToday + 1);
        if (params.creditCost > 0) {
            this.walletTxs.set(params.txId, {
                txId: params.txId,
                userId: params.userId,
                type: 'CREDIT_RESERVATION',
                amountDelta: -params.creditCost,
                creditBucket: rewardDeducted > 0 && purchasedDeducted > 0
                    ? 'MIXED'
                    : rewardDeducted > 0
                        ? 'REWARD'
                        : 'PURCHASED',
                balanceAfter: updatedWallet.availableCredits,
                source: params.featureType,
                referenceId: params.jobId,
                createdAtMs: params.nowMs,
            });
        }
        return {
            reservation: { ...reservation },
            wallet: { ...updatedWallet },
            alreadyExisted: false,
        };
    }
    async settleCreditReservation(params) {
        const existing = this.reservations.get(params.reservationId);
        if (!existing) {
            throw new types_1.UmeServiceError(404, 'RESERVATION_NOT_FOUND', 'Credit reservation not found.');
        }
        if (existing.userId !== params.userId) {
            throw new types_1.UmeServiceError(403, 'PERMISSION_DENIED', 'Reservation belongs to another user.');
        }
        if (existing.status !== 'RESERVED') {
            return { ...existing };
        }
        const settled = {
            ...existing,
            status: 'SETTLED',
            reason: 'Completed and settled',
            resolvedAtMs: params.nowMs,
        };
        this.reservations.set(params.reservationId, settled);
        const wallet = this.wallets.get(params.userId);
        if (existing.creditCost > 0) {
            this.walletTxs.set(params.txId, {
                txId: params.txId,
                userId: params.userId,
                type: 'CREDIT_SETTLEMENT',
                amountDelta: 0,
                creditBucket: existing.rewardDeducted > 0 && existing.purchasedDeducted > 0
                    ? 'MIXED'
                    : existing.rewardDeducted > 0
                        ? 'REWARD'
                        : 'PURCHASED',
                balanceAfter: wallet?.availableCredits ?? 0,
                source: existing.featureType,
                referenceId: existing.jobId,
                createdAtMs: params.nowMs,
            });
        }
        return { ...settled };
    }
    async refundCreditReservation(params) {
        const existing = this.reservations.get(params.reservationId);
        if (!existing) {
            throw new types_1.UmeServiceError(404, 'RESERVATION_NOT_FOUND', 'Credit reservation not found.');
        }
        if (existing.userId !== params.userId) {
            throw new types_1.UmeServiceError(403, 'PERMISSION_DENIED', 'Reservation belongs to another user.');
        }
        const wallet = this.wallets.get(params.userId) ?? makeDefaultWallet(params.userId, params.nowMs);
        if (existing.status === 'REFUNDED') {
            return { reservation: { ...existing }, wallet: { ...wallet } };
        }
        const updatedWallet = {
            ...wallet,
            availableCredits: wallet.availableCredits + existing.creditCost,
            rewardCredits: wallet.rewardCredits + existing.rewardDeducted,
            purchasedCredits: wallet.purchasedCredits + existing.purchasedDeducted,
            lifetimeSpentCredits: Math.max(0, wallet.lifetimeSpentCredits - existing.creditCost),
            updatedAtMs: params.nowMs,
        };
        const refunded = {
            ...existing,
            status: 'REFUNDED',
            reason: params.reason.slice(0, 240),
            resolvedAtMs: params.nowMs,
        };
        const usageKey = `${params.userId}_${existing.dateKey}`;
        const used = this.dailyVideoUsage.get(usageKey) ?? 0;
        if (used > 0) {
            this.dailyVideoUsage.set(usageKey, used - 1);
        }
        this.wallets.set(params.userId, updatedWallet);
        this.reservations.set(params.reservationId, refunded);
        if (existing.creditCost > 0) {
            this.walletTxs.set(params.txId, {
                txId: params.txId,
                userId: params.userId,
                type: 'CREDIT_REFUND',
                amountDelta: existing.creditCost,
                creditBucket: existing.rewardDeducted > 0 && existing.purchasedDeducted > 0
                    ? 'MIXED'
                    : existing.rewardDeducted > 0
                        ? 'REWARD'
                        : 'PURCHASED',
                balanceAfter: updatedWallet.availableCredits,
                source: `refund:${existing.featureType}`,
                referenceId: existing.jobId,
                createdAtMs: params.nowMs,
            });
        }
        return { reservation: { ...refunded }, wallet: { ...updatedWallet } };
    }
}
exports.InMemoryUmeStore = InMemoryUmeStore;
function roundCurrency(value) {
    return Math.round(value * 10000) / 10000;
}
//# sourceMappingURL=store.js.map