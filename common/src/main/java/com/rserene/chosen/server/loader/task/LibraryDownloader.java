package com.rserene.chosen.server.loader.task;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.internal.util.IOUtil;
import com.rserene.chosen.server.loader.exception.InitialFailedException;
import com.rserene.chosen.server.loader.library.Library;
import com.rserene.chosen.server.loader.main.PluginLoader;

/** 从仓库下载缺失的运行库，下载失败时依次尝试下一个仓库。 */
public class LibraryDownloader {
   private final Library library;
   private final File librariesFolder;
   private final File tempLibrariesFolder;

   public LibraryDownloader(Library library, File librariesFolder, File tempLibrariesFolder) {
      this.library = library;
      this.librariesFolder = librariesFolder;
      this.tempLibrariesFolder = tempLibrariesFolder;
   }

   public boolean run() {
      File output = new File(this.librariesFolder, this.library.getFileName());
      File tmp = new File(this.tempLibrariesFolder, this.library.getFileName());
      byte[] bytes = null;

      for (String repository : PluginLoader.repositories) {
         String downloadUrl = repository + this.library.getDownloadUrl();
         LoggerProvider.getLogger().debug("Downloading from " + downloadUrl);

         try {
            bytes = getBytes(new URL(downloadUrl));
            break;
         } catch (Exception e) {
            LoggerProvider.getLogger().debug("Download from " + downloadUrl + " failed.", e);
         }
      }

      if (bytes == null) {
         LoggerProvider.getLogger().error("Unable to download file " + this.library.getFileName() + " from any repository.");
         return false;
      }

      try {
         Files.write(tmp.toPath(), bytes);
         Files.move(tmp.toPath(), output.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
         LoggerProvider.getLogger().info("Downloaded " + output.getName());
         return true;
      } catch (Throwable t) {
         LoggerProvider.getLogger().error("Unable to process file " + this.library.getFileName(), t);
         return false;
      }
   }

   private static byte[] getBytes(URL url) throws IOException {
      HttpURLConnection httpURLConnection = (HttpURLConnection)url.openConnection();
      httpURLConnection.setDoInput(true);
      httpURLConnection.setDoOutput(false);
      httpURLConnection.setConnectTimeout(10000);
      httpURLConnection.connect();
      if (httpURLConnection.getResponseCode() != 200) {
         throw new IOException(httpURLConnection.getResponseCode() + "");
      }

      try (
         InputStream input = httpURLConnection.getInputStream();
         ByteArrayOutputStream output = new ByteArrayOutputStream();
      ) {
         IOUtil.copy(input, output);
         return output.toByteArray();
      }
   }
}
