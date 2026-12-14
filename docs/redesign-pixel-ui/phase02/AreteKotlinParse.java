import java.nio.file.*;
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment;
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles;
import org.jetbrains.kotlin.config.CompilerConfiguration;
import org.jetbrains.kotlin.psi.KtPsiFactory;
import com.intellij.openapi.util.Disposer;
import com.intellij.psi.PsiErrorElement;
import com.intellij.psi.util.PsiTreeUtil;
public class AreteKotlinParse {
 public static void main(String[] args) throws Exception {
  var disposable=Disposer.newDisposable();
  try {
   var env=KotlinCoreEnvironment.createForProduction(disposable,new CompilerConfiguration(),EnvironmentConfigFiles.JVM_CONFIG_FILES);
   var factory=new KtPsiFactory(env.getProject(),false);
   int errors=0;
   for(String arg:args){var path=Path.of(arg); var file=factory.createFile(path.getFileName().toString(),Files.readString(path));var found=PsiTreeUtil.collectElementsOfType(file,PsiErrorElement.class);for(var err:found){System.out.println(arg+": "+err.getErrorDescription());errors++;}}
   System.out.println("Kotlin PSI: "+args.length+" archivos analizados, "+errors+" errores sintácticos; no verifica tipos ni Compose.");if(errors!=0)System.exit(1);
  } finally {Disposer.dispose(disposable);}
 }
}
