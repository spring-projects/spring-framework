/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.util;

import java.io.File;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link FileSystemUtils}.
 *
 * @author Rob Harrop
 * @author Sam Brannen
 * @author Juergen Hoeller
 */
class FileSystemUtilsTests {

	@Test
	void deleteRecursively(@TempDir File tempDir) throws Exception {
		File root = new File(tempDir, "root");
		File child = new File(root, "child");
		File grandchild = new File(child, "grandchild");

		grandchild.mkdirs();

		File bar = new File(child, "bar.txt");
		bar.createNewFile();

		assertThat(root).exists();
		assertThat(child).exists();
		assertThat(grandchild).exists();
		assertThat(bar).exists();

		FileSystemUtils.deleteRecursively(root);

		assertThat(root).doesNotExist();
		assertThat(child).doesNotExist();
		assertThat(grandchild).doesNotExist();
		assertThat(bar).doesNotExist();
	}

	@Test
	@EnabledOnOs(OS.WINDOWS)
	void deleteRecursivelyDoesNotFollowJunctions(@TempDir Path tempDir) throws Exception {
		Path target = Files.createDirectory(tempDir.resolve("target"));
		Path file = Files.createFile(target.resolve("file.txt"));
		Path child = Files.createDirectories(tempDir.resolve("root/child"));
		Path junction = createJunction(child.resolve("junction"), target);
		assertThat(junction.resolve("file.txt")).exists();

		assertThat(FileSystemUtils.deleteRecursively(tempDir.resolve("root"))).isTrue();

		assertThat(tempDir.resolve("root")).doesNotExist();
		assertThat(file).exists();

		Path rootJunction = createJunction(tempDir.resolve("junction"), target);
		assertThat(FileSystemUtils.deleteRecursively(rootJunction)).isTrue();

		assertThat(rootJunction).doesNotExist();
		assertThat(file).exists();
	}

	@Test
	@EnabledOnOs(OS.WINDOWS)
	void deleteRecursivelyWithJunctionToNonExistingDirectory(@TempDir Path tempDir) throws Exception {
		Path root = Files.createDirectory(tempDir.resolve("root"));
		Path target = Files.createDirectory(tempDir.resolve("target"));
		createJunction(root.resolve("junction"), target);
		Files.delete(target);

		assertThat(FileSystemUtils.deleteRecursively(root)).isTrue();

		assertThat(root).doesNotExist();
	}

	@Test
	void copyRecursively(@TempDir File tempDir) throws Exception {
		File src = new File(tempDir, "src");
		File child = new File(src, "child");
		File grandchild = new File(child, "grandchild");

		grandchild.mkdirs();

		File bar = new File(child, "bar.txt");
		bar.createNewFile();

		assertThat(src).exists();
		assertThat(child).exists();
		assertThat(grandchild).exists();
		assertThat(bar).exists();

		File dest = new File(tempDir, "/dest");
		FileSystemUtils.copyRecursively(src, dest);

		assertThat(dest).exists();
		assertThat(new File(dest, "child")).exists();
		assertThat(new File(dest, "child/bar.txt")).exists();

		String destPath = dest.toString().replace('\\', '/');
		if (!destPath.startsWith("/")) {
			destPath = "/" + destPath;
		}
		URI uri = URI.create("jar:file:" + destPath + "/archive.zip");
		Map<String, String> env = Map.of("create", "true");
		FileSystem zipfs = FileSystems.newFileSystem(uri, env);
		Path ziproot = zipfs.getPath("/");
		FileSystemUtils.copyRecursively(src.toPath(), ziproot);

		assertThat(zipfs.getPath("/child")).exists();
		assertThat(zipfs.getPath("/child/bar.txt")).exists();

		zipfs.close();
		FileSystemUtils.deleteRecursively(src);
		assertThat(src).doesNotExist();
	}

	private static Path createJunction(Path junction, Path target) throws Exception {
		Process process = new ProcessBuilder("cmd", "/c", "mklink", "/J", junction.toString(), target.toString())
				.redirectErrorStream(true).start();
		process.getInputStream().readAllBytes();
		assertThat(process.waitFor()).isZero();
		return junction;
	}

}
