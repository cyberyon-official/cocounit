import java.io.BufferedInputStream;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.jacoco.core.analysis.Analyzer;
import org.jacoco.core.analysis.IClassCoverage;
import org.jacoco.core.analysis.ICounter;
import org.jacoco.core.data.ExecutionData;
import org.jacoco.core.data.ExecutionDataReader;
import org.jacoco.core.data.ExecutionDataStore;
import org.jacoco.core.data.SessionInfo;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;

/** Prints, tab-separated, the class files below some folders and the lines each traced JVM ran. */
public final class Probe {
    private static PrintStream out;

    /** Arguments: the trace file or "-", the project folder, then class folders relative to it. */
    public static void main(String[] arguments) throws IOException, GeneralSecurityException {
        out = new PrintStream(new FileOutputStream(FileDescriptor.out), false, "UTF-8");
        Path project = Paths.get(arguments[1]);
        Map<Long, List<String>> filesByClassId = new HashMap<>();
        for (String folder : Arrays.asList(arguments).subList(2, arguments.length)) {
            try (Stream<Path> tree = Files.walk(project.resolve(folder))) {
                for (Path file : tree.filter(path -> path.toString().endsWith(".class")).sorted()
                        .collect(Collectors.toList())) {
                    printClass(project.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file),
                            filesByClassId);
                }
            }
        }
        if (!arguments[0].equals("-")) {
            printTrace(Paths.get(arguments[0]), project, filesByClassId);
        }
        out.flush();
    }

    private static void printClass(String name, byte[] content, Map<Long, List<String>> filesByClassId)
            throws GeneralSecurityException {
        byte[] compared = content;
        try {
            ClassWriter withoutDebug = new ClassWriter(0);
            new ClassReader(content).accept(withoutDebug, ClassReader.SKIP_DEBUG);
            new Analyzer(new ExecutionDataStore(), coverage -> {
                filesByClassId.computeIfAbsent(coverage.getId(), id -> new ArrayList<>()).add(name);
                printLines("code", name, coverage, ICounter.FULLY_COVERED | ICounter.NOT_COVERED);
            }).analyzeClass(content, name);
            compared = withoutDebug.toByteArray();
        } catch (IOException | RuntimeException unreadable) {
            // A test resource may be a broken class file on purpose.
        }
        out.println("class\t" + name + "\t"
                + new BigInteger(1, MessageDigest.getInstance("SHA-256").digest(compared)).toString(16));
    }

    private static void printTrace(Path trace, Path project, Map<Long, List<String>> filesByClassId)
            throws IOException {
        List<SessionInfo> sessions = new ArrayList<>();
        List<ExecutionDataStore> executions = new ArrayList<>();
        try (InputStream input = new BufferedInputStream(Files.newInputStream(trace))) {
            ExecutionDataReader reader = new ExecutionDataReader(input);
            reader.setSessionInfoVisitor(session -> {
                sessions.add(session);
                executions.add(new ExecutionDataStore());
            });
            reader.setExecutionDataVisitor(data -> executions.get(executions.size() - 1).put(data));
            reader.read();
        }
        for (int index = 0; index < sessions.size(); index++) {
            out.println("session\t" + sessions.get(index).getStartTimeStamp());
            ExecutionDataStore execution = executions.get(index);
            for (ExecutionData data : execution.getContents()) {
                for (String name : filesByClassId.getOrDefault(data.getId(), Collections.emptyList())) {
                    new Analyzer(execution, coverage -> printLines("ran", name, coverage, ICounter.FULLY_COVERED))
                            .analyzeClass(Files.readAllBytes(project.resolve(name)), name);
                }
            }
        }
    }

    private static void printLines(String kind, String name, IClassCoverage coverage, int status) {
        out.println(kind + "\t" + name + "\t" + coverage.getSourceFileName() + "\t"
                + IntStream.rangeClosed(Math.max(coverage.getFirstLine(), 0), coverage.getLastLine())
                        .filter(line -> (coverage.getLine(line).getStatus() & status) != 0)
                        .mapToObj(String::valueOf).collect(Collectors.joining(",")));
    }
}
