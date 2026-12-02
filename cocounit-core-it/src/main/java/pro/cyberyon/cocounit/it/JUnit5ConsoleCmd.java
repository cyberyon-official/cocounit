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

package pro.cyberyon.cocounit.it;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import pro.cyberyon.cocounit.Config;

/**
 * Runs the given test class with the JUnit Platform console launcher
 * (JUnit 5+) and the Cocounit agent.
 */
public class JUnit5ConsoleCmd extends JavaCmd {

    /** Main class of the JUnit Platform console launcher */
    public static final String CONSOLE_LAUNCHER = "org.junit.platform.console.ConsoleLauncher";

    private final String mTestClass;

    /**
     * Constructor.  The classpath must include the console launcher
     * (standalone) jar.
     */
    public JUnit5ConsoleCmd(File cwd, String[] classpath, String testClass, Config.AgentMode cocounitMode, String cocounitOptions) {
        super(cwd, classpath, CONSOLE_LAUNCHER, cocounitMode, cocounitOptions);
        this.mTestClass = testClass;
    }

    @Override
    protected String[] getCommand() {
        List<String> command = new ArrayList<String>(Arrays.asList(super.getCommand()));
        command.add("execute");
        command.add("--disable-banner");
        command.add("--disable-ansi-colors");
        command.add("--details=summary");
        command.add("--select-class=" + mTestClass);
        return command.toArray(new String[command.size()]);
    }
}
