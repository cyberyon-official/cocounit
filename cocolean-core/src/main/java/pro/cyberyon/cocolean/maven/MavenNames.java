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

public final class MavenNames {
    // Surefire.
    public static final String SUREFIRE_PLUGIN_VM = "org/apache/maven/plugin/surefire/SurefirePlugin";
    public static final String SUREFIRE_PLUGIN_BIN = "org.apache.maven.plugin.surefire.SurefirePlugin";

    /** Surefire mojo (SurefirePlugin was renamed to SurefireMojo in Surefire 3.x) */
    public static final String SUREFIRE_MOJO_VM = "org/apache/maven/plugin/surefire/SurefireMojo";
    public static final String SUREFIRE_MOJO_BIN = "org.apache.maven.plugin.surefire.SurefireMojo";

    public static final String FAILSAFE_PLUGIN_VM = "org/apache/maven/plugin/failsafe/IntegrationTestMojo";
    public static final String FAILSAFE_PLUGIN_BIN = "org.apache.maven.plugin.failsafe.IntegrationTestMojo";

    public static final String ABSTRACT_SUREFIRE_MOJO_VM = "org/apache/maven/plugin/surefire/AbstractSurefireMojo";
    public static final String SUREFIRE_INTERCEPTOR_CLASS_VM = "pro/cyberyon/cocolean/maven/SurefireMojoInterceptor";

    public static final String MOJO_EXECUTION_EXCEPTION_BIN = "org.apache.maven.plugin.MojoExecutionException";

    public static final String EXECUTE_MNAME = "execute";
    public static final String EXECUTE_MDESC = "()V";
}
