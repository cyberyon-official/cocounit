/*
 * Copyright 2014-present Milos Gligoric
 * Modifications Copyright 2026-present Cyberyon (Cocounit, a fork of Ekstazi)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package pro.cyberyon.cocounit.maven;

import org.apache.maven.plugin.MojoExecutionException;

import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;

import java.io.File;
import java.nio.file.Files;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.data.Storer;
import pro.cyberyon.cocounit.monitor.CoverageMonitor;
import pro.cyberyon.cocounit.util.FileUtil;
import pro.cyberyon.cocounit.Names;

/**
 * Removes the Cocounit directory and the database files no program holds, but a read-only database.
 */
@Mojo(name = "clean", defaultPhase = LifecyclePhase.CLEAN)
public class CleanCocounitMojo extends AbstractCocounitMojo {

    public void execute() throws MojoExecutionException {
        File dotCocounit = Config.createRootDir(parentdir);
        if (dotCocounit.exists()) {
            FileUtil.deleteDirectory(dotCocounit);
        }
        // Linux unlinks a held file: its build would lose it.
        boolean isHeld = new Storer(dotCocounit).isHeld();
        File[] files = isHeld ? new File[] { new File(parentdir, Names.DATABASE_FILE_NAME) }
                : parentdir.listFiles((directory, name) -> CoverageMonitor.isDatabaseFileName(name));
        if (files == null && parentdir.isDirectory()) {
            getLog().warn("Cocounit cannot list " + parentdir + ": a permission denies it. cocounit:clean leaves its"
                    + " database files in place: check its permissions.");
        }
        for (File file : files == null ? new File[0] : files) {
            if (isHeld) {
                getLog().warn("Cocounit cannot delete " + file + ": another program may hold it open. Close that"
                        + " program, then run cocounit:clean again.");
                continue;
            }
            boolean isReadable = Files.isReadable(file.toPath());
            // Windows deletes a read-only file: delete() clears the attribute.
            if (isReadable && file.isFile() && file.getName().equals(Names.DATABASE_FILE_NAME)
                    && !Files.isWritable(file.toPath())) {
                getLog().warn("Cocounit keeps " + file + ": it is read-only. To delete it, clear its read-only"
                        + " attribute or remove the permission entry denying write, then run cocounit:clean again.");
                continue;
            }
            if ((file.exists() && !isReadable) || (!file.delete() && file.exists())) {
                String denied = isReadable ? "the delete" : "the read";
                getLog().warn("Cocounit cannot delete " + file + ", and no build holds it: " + (file.isDirectory()
                        ? "a directory is at the database path. cocounit:clean leaves it in place: remove it by hand."
                        : "a permission denies " + denied + ". cocounit:clean leaves it in place: check its"
                                + " permissions, or remove it by hand."));
            }
        }
    }
}
