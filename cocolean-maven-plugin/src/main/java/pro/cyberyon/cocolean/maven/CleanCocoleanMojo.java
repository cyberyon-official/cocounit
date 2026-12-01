/*
 * Copyright 2014-present Milos Gligoric
 * Modifications Copyright 2026-present Cyberyon (Cocolean, a fork of Ekstazi)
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

package pro.cyberyon.cocolean.maven;

import org.apache.maven.plugin.MojoExecutionException;

import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;

import java.io.File;

import pro.cyberyon.cocolean.util.FileUtil;
import pro.cyberyon.cocolean.Names;

/**
 * Removes Cocolean directories.
 */
@Mojo(name = "clean", defaultPhase = LifecyclePhase.CLEAN)
public class CleanCocoleanMojo extends AbstractCocoleanMojo {

    public void execute() throws MojoExecutionException {
        File dotCocolean = new File(parentdir, Names.COCOLEAN_ROOT_DIR_NAME);
        if (dotCocolean.exists()) {
            FileUtil.deleteDirectory(dotCocolean);
        }
    }
}
