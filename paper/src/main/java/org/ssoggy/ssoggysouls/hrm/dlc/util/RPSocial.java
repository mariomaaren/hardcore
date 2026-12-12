/*
RevivePlus by Cera and Jakeccz
Copyright (C) 2026 Commune

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with RevivePlus.  If not, see <https://www.gnu.org/licenses/>
 */

package org.ssoggy.ssoggysouls.hrm.dlc.util;

import com.google.common.collect.Maps;
import org.ssoggy.ssoggysouls.hrm.dlc.enums.SOCIALENUM;

import org.jetbrains.annotations.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

public class RPSocial {
    private final UUID storedUuid;
    public RPSocial(UUID uuid) {
        this.storedUuid = uuid;
    }

    public boolean setRelationTo(UUID uuid, @Nullable SOCIALENUM relationship) {
        if (relationship == null) { // technically could be another function but I enjoy flexible code
            boolean changed = RPStatic.SOCIAL_STORAGE.hasValue(this.storedUuid.toString(), uuid.toString());
            if (changed) {
                RPStatic.SOCIAL_STORAGE.removeValue(this.storedUuid.toString(), uuid.toString());
            }
            return changed;
        }
        return RPStatic.SOCIAL_STORAGE.setValueIfChanged(this.storedUuid.toString(), uuid.toString(), relationship.name());
    }

    private SOCIALENUM riskyOrDefault(String risky, SOCIALENUM def) {
        try {
            return SOCIALENUM.valueOf(risky);
        } catch (Exception ignored) {
            return def;
        }
    }

    public SOCIALENUM getRelationTo(UUID uuid) {
        return riskyOrDefault(RPStatic.SOCIAL_STORAGE.getValue(this.storedUuid.toString(), uuid.toString()), SOCIALENUM.UNTRUSTED);
    }

    public Map<UUID, SOCIALENUM> getRelationsToAll(@Nullable BiPredicate<? super UUID, ? super SOCIALENUM> filter) {
        try {
            Map<UUID, SOCIALENUM> result = Maps.newHashMap();
            RPStatic.SOCIAL_STORAGE.getTable(this.storedUuid.toString()).forEach((rawKey, rawValue) -> {
                try {
                    UUID k = UUID.fromString(rawKey);
                    // A non-String stored value throws ClassCastException, not IllegalArgumentException
                    SOCIALENUM v = riskyOrDefault(rawValue instanceof String s ? s : null, SOCIALENUM.UNTRUSTED);
                    if (filter == null || filter.test(k, v)) {
                        result.put(k, v);
                    }
                } catch (IllegalArgumentException | ClassCastException ignored) {
                    // Skip corrupt entries
                }
            });
            return result;
        } catch (Exception ignore) {
            return Maps.newHashMapWithExpectedSize(0);
        }
    }

    public void saveChanges() {
        RPStatic.SOCIAL_STORAGE.saveConfig();
    }
}
