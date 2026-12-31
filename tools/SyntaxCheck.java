import javax.tools.*;
import com.sun.source.util.JavacTask;
import java.nio.file.*;
import java.util.*;
public class SyntaxCheck {
    public static void main(String[] args)throws Exception{
        JavaCompiler compiler=ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics=new DiagnosticCollector<>();
        List<Path> files=new ArrayList<>();
        try(var paths=Files.walk(Paths.get(args[0]))){
            paths.filter(p->p.toString().endsWith(".java")).forEach(files::add);
        }
        try(StandardJavaFileManager manager=compiler.getStandardFileManager(
                diagnostics,null,java.nio.charset.StandardCharsets.UTF_8)){
            JavacTask task=(JavacTask)compiler.getTask(null,manager,diagnostics,
                List.of("-proc:none","--release","17"),null,manager.getJavaFileObjectsFromPaths(files));
            task.parse();
        }
        int errors=0;
        for(var d:diagnostics.getDiagnostics())if(d.getKind()==Diagnostic.Kind.ERROR){
            errors++;
            System.err.println(d);
        }
        if(errors>0)throw new AssertionError(errors+" syntax errors");
        System.out.println(files.size()+" Java source files parsed successfully (syntax only; not Android type checking)");
    }
}
