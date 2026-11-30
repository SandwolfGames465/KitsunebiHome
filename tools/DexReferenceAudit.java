import java.io.File;
import java.util.*;
import java.util.jar.JarFile;
import org.jf.dexlib2.DexFileFactory;
import org.jf.dexlib2.Opcodes;
import org.jf.dexlib2.dexbacked.DexBackedDexFile;
import org.jf.dexlib2.iface.MultiDexContainer;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.*;
import org.jf.dexlib2.iface.reference.TypeReference;

/** Every class type id in every shipped DEX must resolve to the APK or supplied platform jars.
 * This is structural class resolution, not method/field linkage or reflective/native loading.
 */
public final class DexReferenceAudit {
  // AOSP DEX-format SYSTEM annotations, not public SDK class dependencies.
  // SourceDebugExtension is documented in AOSP dalvik commit 2f07b19.
  static final Set<String> VM_METADATA = new TreeSet<String>();
  static {
    for(String name:new String[]{"AnnotationDefault","EnclosingClass","EnclosingMethod","InnerClass","MemberClasses","MethodParameters","Signature","SourceDebugExtension","Throws"})
      VM_METADATA.add("Ldalvik/annotation/"+name+";");
  }
  static void annotations(Iterable<? extends Annotation> list, Set<String> system, Set<String> runtime) {
    for(Annotation a:list) if(VM_METADATA.contains(a.getType())) {
      if(a.getVisibility()==2) system.add(a.getType()); else runtime.add(a.getType());
    }
  }
  static void runtimeUse(Object reference, Set<String> runtime) {
    if(reference==null) return;
    String text=reference.toString();
    for(String type:VM_METADATA) if(text.contains(type)) runtime.add(type);
  }
  public static void main(String[] args) throws Exception {
    if (args.length < 2) throw new IllegalArgumentException("APK plus Android platform jar required");
    Set<String> systemMetadata=new TreeSet<String>(), runtimeMetadata=new TreeSet<String>();
    Set<String> defined = new TreeSet<String>(), platform = new TreeSet<String>(), refs = new TreeSet<String>();
    Map<String,Set<String>> origins = new TreeMap<String,Set<String>>();
    MultiDexContainer<? extends DexBackedDexFile> apk = DexFileFactory.loadDexContainer(new File(args[0]), Opcodes.forApi(36));
    List<String> entries = apk.getDexEntryNames();
    if(entries.isEmpty()) throw new IllegalStateException("APK has no DEX");
    for(String entry:entries) {
      DexBackedDexFile dex = apk.getEntry(entry).getDexFile();
      for(ClassDef c:dex.getClasses()) {
        if(!defined.add(c.getType())) throw new IllegalStateException("Duplicate DEX definition "+c.getType());
        runtimeUse(c.getSuperclass(),runtimeMetadata); runtimeUse(c.getInterfaces(),runtimeMetadata);
        annotations(c.getAnnotations(),systemMetadata,runtimeMetadata);
        for(Iterable<? extends Field> fields:Arrays.asList(c.getStaticFields(),c.getInstanceFields())) for(Field f:fields) {
          runtimeUse(f.getType(),runtimeMetadata);runtimeUse(f.getInitialValue(),runtimeMetadata);
          annotations(f.getAnnotations(),systemMetadata,runtimeMetadata);
        }
        for(Method m:c.getMethods()) {
          runtimeUse(m.getReturnType(),runtimeMetadata);runtimeUse(m.getParameterTypes(),runtimeMetadata);
          annotations(m.getAnnotations(),systemMetadata,runtimeMetadata);
          for(MethodParameter p:m.getParameters()) annotations(p.getAnnotations(),systemMetadata,runtimeMetadata);
          MethodImplementation code=m.getImplementation(); if(code==null) continue;
          for(TryBlock<? extends ExceptionHandler> block:code.getTryBlocks())
            for(ExceptionHandler h:block.getExceptionHandlers()) runtimeUse(h.getExceptionType(),runtimeMetadata);
          for(Instruction instruction:code.getInstructions()) {
            if(instruction instanceof ReferenceInstruction) runtimeUse(((ReferenceInstruction)instruction).getReference(),runtimeMetadata);
            if(instruction instanceof DualReferenceInstruction) runtimeUse(((DualReferenceInstruction)instruction).getReference2(),runtimeMetadata);
          }
        }
      }
      for(TypeReference t:dex.getTypeReferences()) {
        String name=t.getType(); while(name.startsWith("[")) name=name.substring(1);
        if(!name.startsWith("L")) continue;
        refs.add(name);
        if(!origins.containsKey(name)) origins.put(name,new TreeSet<String>());
        origins.get(name).add(entry);
      }
    }
    for(int i=1;i<args.length;i++) try(JarFile jar=new JarFile(args[i])) {
      Enumeration<java.util.jar.JarEntry> all=jar.entries();
      while(all.hasMoreElements()) {
        String name=all.nextElement().getName();
        if(name.endsWith(".class")) platform.add("L"+name.substring(0,name.length()-6)+";");
      }
    }
    Set<String> missing=new TreeSet<String>(refs);missing.removeAll(defined);missing.removeAll(platform);
    System.out.println("DEX files "+entries.size()+", definitions "+defined.size()+", referenced classes "+refs.size()+", platform classes "+platform.size());
    Set<String> metadata=new TreeSet<String>(missing);metadata.retainAll(VM_METADATA);metadata.retainAll(systemMetadata);metadata.removeAll(runtimeMetadata);
    for(String type:metadata) System.out.println("VM SYSTEM annotation "+type+" (metadata only, no executable/signature usage)");
    missing.removeAll(metadata);
    for(String name:missing) System.out.println("MISSING "+name+" in "+origins.get(name));
    System.out.println("Unresolved class references "+missing.size());
    if(!missing.isEmpty()) System.exit(1);
  }
}
