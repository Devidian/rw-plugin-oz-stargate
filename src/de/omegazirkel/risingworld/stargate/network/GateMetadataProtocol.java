package de.omegazirkel.risingworld.stargate.network;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import de.omegazirkel.risingworld.stargate.network.GateNetworkClient.GateMetadata;
import de.omegazirkel.risingworld.stargate.network.GateNetworkClient.WorldInfo;
import de.omegazirkel.risingworld.stargate.sector.SectorAddress;

/** Optional v1 fields. Malformed or incomplete extensions must not break address synchronization. */
final class GateMetadataProtocol {
    private GateMetadataProtocol() { }

    static Map<String, Object> payload(String id, GateMetadata data) {
        Map<String, Object> result = new HashMap<>();
        result.put("gateId", id);
        if (data == null) return result;
        if (data.sector() != null) {
            result.put("sectorX", data.sector().x());
            result.put("sectorZ", data.sector().z());
        }
        if (data.region() != null) result.put("region", data.region());
        if (data.biome() != null) result.put("biome", data.biome());
        return result;
    }

    static GateMetadata read(JsonObject gate) {
        String owner = text(gate, "serverId");
        if (owner == null) return null;
        Integer x = coordinate(gate.get("sectorX"));
        Integer z = coordinate(gate.get("sectorZ"));
        return new GateMetadata(owner, x == null || z == null ? null : new SectorAddress(x, z),
                text(gate, "region"), text(gate, "biome"));
    }

    static List<WorldInfo> worlds(JsonObject payload, String localServer) {
        JsonElement list = payload.get("worlds");
        if (list == null || !list.isJsonArray()) return null;
        List<WorldInfo> result = new ArrayList<>();
        for (JsonElement row : list.getAsJsonArray()) {
            if (!row.isJsonObject()) return null;
            JsonObject world = row.getAsJsonObject();
            String id = text(world, "serverId");
            String name = text(world, "name");
            JsonElement online = world.get("online");
            if (id == null || name == null || online == null || !online.isJsonPrimitive()
                    || !online.getAsJsonPrimitive().isBoolean()) return null;
            if (!id.equals(localServer)) result.add(new WorldInfo(id, name, online.getAsBoolean()));
        }
        result.sort(Comparator.comparing(WorldInfo::name).thenComparing(WorldInfo::serverId));
        return List.copyOf(result);
    }

    private static String text(JsonObject object, String key) {
        JsonElement data = object.get(key);
        if (data == null || !data.isJsonPrimitive() || !data.getAsJsonPrimitive().isString()) return null;
        String value = data.getAsString().trim();
        return value.isEmpty() || value.length() > 256 ? null : value;
    }

    private static Integer coordinate(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return null;
        try { return value.getAsBigDecimal().intValueExact(); }
        catch (ArithmeticException | NumberFormatException invalid) { return null; }
    }
}
