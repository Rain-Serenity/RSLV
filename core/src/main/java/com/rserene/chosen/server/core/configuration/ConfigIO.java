package com.rserene.chosen.server.core.configuration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader.Builder;

/**
 * 配置文件读写工具。
 *
 * <p>写回磁盘时统一采用 “先写临时文件，再原子替换” 的方式：
 * <ul>
 *    <li>写盘过程中崩溃不会留下半个配置文件；</li>
 *    <li>生成的内容与磁盘现有内容完全一致时不落盘，
 *        避免每次关闭都用（等价的）内容把用户手工编辑过的文件重写一遍。</li>
 * </ul>
 */
public final class ConfigIO {
   private ConfigIO() {
   }

   /**
    * 只在 “文件中本来就有这个键” 且 “值确实不同” 时才写入节点。
    *
    * <p>原因：configurate-yaml 只能保留文件头注释，节点上的注释在 load/save 之后会丢失。
    * 因此不能无条件重写配置文件，否则用户手工编辑时看到的中文注释会被抹掉。
    *
    * @return true 表示值发生了变化（需要写回磁盘）。
    */
   public static boolean setValue(CommentedConfigurationNode node, Object value) throws SerializationException {
      if (value == null || node.virtual()) {
         return false;
      }

      Object raw = node.raw();
      if (raw != null && String.valueOf(raw).equals(String.valueOf(value))) {
         return false;
      }

      node.set(value);
      return true;
   }

   static YamlConfigurationLoader loader(File file) {
      return ((Builder)YamlConfigurationLoader.builder().file(file)).indent(2).nodeStyle(NodeStyle.BLOCK).build();
   }

   static CommentedConfigurationNode load(File file) throws ConfigurateException {
      return (CommentedConfigurationNode)loader(file).load();
   }

   /**
    * 将节点写回文件。
    *
    * @return true 表示文件内容确实发生了变化并已写回，false 表示内容一致、未写盘。
    */
   static boolean saveIfChanged(File file, CommentedConfigurationNode node) throws IOException {
      File parent = file.getAbsoluteFile().getParentFile();
      if (parent != null && !parent.exists()) {
         Files.createDirectories(parent.toPath());
      }

      File tmp = File.createTempFile(file.getName() + ".", ".tmp", parent);

      try {
         loader(tmp).save(node);
         if (file.exists() && Files.mismatch(file.toPath(), tmp.toPath()) == -1L) {
            return false;
         }

         Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
         return true;
      } finally {
         Files.deleteIfExists(tmp.toPath());
      }
   }
}
