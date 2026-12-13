package com.rserene.chosen.server.core.main;

import java.io.IOException;
import java.util.Properties;
import lombok.Generated;

public class BuildManifest {
   private String version;

   public void read() throws IOException {
      Properties properties = new Properties();
      properties.load(this.getClass().getResourceAsStream("/build.properties"));
      this.version = properties.getProperty("version");
   }

   @Generated
   public String getVersion() {
      return this.version;
   }
}
