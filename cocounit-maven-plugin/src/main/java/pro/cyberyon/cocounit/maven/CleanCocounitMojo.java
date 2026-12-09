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

import pro.cyberyon.cocounit.util.FileUtil;
import pro.cyberyon.cocounit.Names;

/**
 * Removes the Cocounit directory and the database.
 */
@Mojo(name = "clean", defaultPhase = LifecyclePhase.CLEAN)
public class CleanCocounitMojo extends AbstractCocounitMojo {

    public void execute() throws MojoExecutionException {
        File dotCocounit = new File(parentdir, Names.COCOUNIT_ROOT_DIR_NAME);
        if (dotCocounit.exists()) {
            FileUtil.deleteDirectory(dotCocounit);
        }
        File database = new File(parentdir, Names.DATABASE_FILE_NAME);
        if (!database.delete() && database.exists()) {
            getLog().warn("Cocounit cannot delete " + database + ": another program may hold it open. Close that"
                    + " program, then run cocounit:clean again.");
        }
    }
}
