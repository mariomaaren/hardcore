package org.ssoggy.ssoggysouls.hrm.dlc.shared;

import java.util.Map;
import java.util.UUID;

public final class DlcTrustService {
    private DlcTrustService() {
    }

    public record TrustResult(DlcCommandResult result, String targetMessage) {
    }

    public static TrustResult execute(UUID playerUuid,
                                      String playerName,
                                      UUID targetUuid,
                                      String targetName,
                                      DlcTrustAction action) {
        DlcNames.cache(playerUuid, playerName);
        if (targetUuid != null && targetName != null) {
            DlcNames.cache(targetUuid, targetName);
        }

        if (action == DlcTrustAction.INFO) {
            return new TrustResult(showTrustList(playerUuid), null);
        }

        if (targetUuid == null || targetName == null || targetName.isBlank()) {
            return new TrustResult(DlcCommandResult.fail(DlcMessages.get("trust-usage")), null);
        }

        if (playerUuid.equals(targetUuid)) {
            return new TrustResult(DlcCommandResult.fail(DlcMessages.get("trust-self")), null);
        }

        DlcSocial social = new DlcSocial(playerUuid);
        DlcSocial targetSocial = new DlcSocial(targetUuid);
        DlcRelation currentRelation = social.getRelationTo(targetUuid);
        DlcRelation theirRelation = targetSocial.getRelationTo(playerUuid);

        return switch (action) {
            case BLOCK -> handleBlock(social, targetSocial, playerUuid, targetUuid, targetName, currentRelation, theirRelation);
            case REVOKE -> handleRevoke(social, targetSocial, playerUuid, targetUuid, targetName, currentRelation, theirRelation);
            case GRANT -> handleGrant(social, targetSocial, playerUuid, targetUuid, targetName, playerName, currentRelation, theirRelation);
            case INFO -> new TrustResult(showTrustList(playerUuid), null);
        };
    }

    private static TrustResult handleBlock(DlcSocial social,
                                           DlcSocial targetSocial,
                                           UUID playerUuid,
                                           UUID targetUuid,
                                           String targetName,
                                           DlcRelation currentRelation,
                                           DlcRelation theirRelation) {
        if (currentRelation == DlcRelation.BLOCKED) {
            return new TrustResult(DlcCommandResult.info(DlcMessages.get("trust-already-blocked", "target", targetName)), null);
        }

        boolean changed = social.setRelationTo(targetUuid, DlcRelation.BLOCKED);
        if (changed) {
            social.saveChanges();
        }
        if (theirRelation.isTrustworthy()) {
            boolean targetChanged = targetSocial.setRelationTo(playerUuid, DlcRelation.UNTRUSTED);
            if (targetChanged) {
                targetSocial.saveChanges();
            }
        }
        return new TrustResult(DlcCommandResult.success(DlcMessages.get("trust-blocked", "target", targetName)), null);
    }

    private static TrustResult handleRevoke(DlcSocial social,
                                            DlcSocial targetSocial,
                                            UUID playerUuid,
                                            UUID targetUuid,
                                            String targetName,
                                            DlcRelation currentRelation,
                                            DlcRelation theirRelation) {
        if (currentRelation == DlcRelation.UNTRUSTED) {
            return new TrustResult(DlcCommandResult.info(DlcMessages.get("trust-none", "target", targetName)), null);
        }

        boolean changed = social.setRelationTo(targetUuid, null);
        if (theirRelation == DlcRelation.FRIENDS) {
            boolean targetChanged = targetSocial.setRelationTo(playerUuid, DlcRelation.TRUSTED);
            if (targetChanged) {
                targetSocial.saveChanges();
            }
        }
        if (changed) {
            social.saveChanges();
        }
        return new TrustResult(DlcCommandResult.success(DlcMessages.get("trust-revoked", "target", targetName)), null);
    }

    @SuppressWarnings("java:S107")
    private static TrustResult handleGrant(DlcSocial social,
                                           DlcSocial targetSocial,
                                           UUID playerUuid,
                                           UUID targetUuid,
                                           String targetName,
                                           String playerName,
                                           DlcRelation currentRelation,
                                           DlcRelation theirRelation) {
        if (currentRelation.isTrustworthy()) {
            return new TrustResult(DlcCommandResult.info(DlcMessages.get("trust-already", "target", targetName)), null);
        }
        if (theirRelation == DlcRelation.BLOCKED) {
            return new TrustResult(DlcCommandResult.fail(DlcMessages.get("trust-blocked-you")), null);
        }
        if (theirRelation == DlcRelation.TRUSTED) {
            boolean changed = social.setRelationTo(targetUuid, DlcRelation.FRIENDS);
            boolean targetChanged = targetSocial.setRelationTo(playerUuid, DlcRelation.FRIENDS);
            if (changed || targetChanged) {
                social.saveChanges();
            }
            return new TrustResult(
                    DlcCommandResult.success(DlcMessages.get("trust-friends", "target", targetName)),
                    DlcMessages.get("trust-friends-target", "player", playerName)
            );
        }

        boolean changed = social.setRelationTo(targetUuid, DlcRelation.TRUSTED);
        if (changed) {
            social.saveChanges();
        }
        return new TrustResult(DlcCommandResult.success(DlcMessages.get("trust-granted", "target", targetName)), null);
    }

    private static DlcCommandResult showTrustList(UUID playerUuid) {
        StringBuilder builder = new StringBuilder(DlcMessages.get("trust-list-header"));
        Map<UUID, DlcRelation> relations = new DlcSocial(playerUuid).getRelationsToAll((uuid, relation) -> relation != DlcRelation.UNTRUSTED);
        if (relations.isEmpty()) {
            return DlcCommandResult.info(DlcMessages.get("trust-list-empty"));
        }

        relations.forEach((uuid, relation) -> {
            String username = DlcNames.getOrDefault(uuid, uuid.toString());
            builder.append('\n').append(DlcMessages.get("trust-list-entry", "player", username, "relation", relation));
        });
        return DlcCommandResult.raw(builder.toString());
    }
}
