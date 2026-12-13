package com.rserene.chosen.server.core.auth.serialize;

import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.Map.Entry;
import com.rserene.chosen.server.api.internal.util.ValueUtil;
import com.rserene.chosen.server.api.profile.GameProfile;
import com.rserene.chosen.server.api.profile.Property;

/** Mojang / LittleSkin 的 hasJoined 响应 <-> {@link GameProfile}。 */
public class GameProfileSerializer implements JsonSerializer<GameProfile>, JsonDeserializer<GameProfile> {
   @Override
   public GameProfile deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context) throws JsonParseException {
      GameProfile ret = new GameProfile();
      HashMap<String, Property> propertyMap = new HashMap<>();
      ret.setPropertyMap(propertyMap);
      if (!json.isJsonObject()) {
         return ret;
      }

      JsonObject root = json.getAsJsonObject();
      ret.setId(ValueUtil.getUuidOrNull(root.get("id").getAsString()));
      if (root.has("name")) {
         ret.setName(root.get("name").getAsString());
      }

      JsonElement properties = root.get("properties");
      if (properties == null) {
         return ret;
      }

      if (properties.isJsonObject()) {
         for (Entry<String, JsonElement> entry : properties.getAsJsonObject().entrySet()) {
            if (entry.getValue().isJsonArray()) {
               for (JsonElement element : entry.getValue().getAsJsonArray()) {
                  propertyMap.put(entry.getKey(), context.deserialize(element, Property.class));
               }
            }
         }
      } else if (properties.isJsonArray()) {
         for (JsonElement element : properties.getAsJsonArray()) {
            Property value = context.deserialize(element, Property.class);
            propertyMap.put(value.getName(), value);
         }
      }

      return ret;
   }

   @Override
   public JsonElement serialize(GameProfile src, Type typeOfSrc, JsonSerializationContext context) {
      JsonObject ret = new JsonObject();
      ret.addProperty("id", src.getId().toString().replace("-", ""));
      ret.addProperty("name", src.getName());
      JsonArray properties = new JsonArray();
      ret.add("properties", properties);

      for (Entry<String, Property> entry : src.getPropertyMap().entrySet()) {
         properties.add(context.serialize(entry.getValue(), Property.class));
      }

      return ret;
   }
}
