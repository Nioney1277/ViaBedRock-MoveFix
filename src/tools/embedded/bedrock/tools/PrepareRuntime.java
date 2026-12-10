package embedded.bedrock.tools;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import net.lenni0451.classtransform.TransformerManager;
import net.lenni0451.classtransform.additionalclassprovider.LazyFileClassProvider;
import net.lenni0451.classtransform.mixinstranslator.MixinsTranslator;
import net.lenni0451.classtransform.utils.tree.BasicClassProvider;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Applies upstream's own compatibility patches at build time, rather than installing an agent. */
public final class PrepareRuntime {
    public static void main(String[] args) throws Exception {
        File input = new File(args[0]); Path classes = Path.of(args[1]);
        int transformed = 0;
        try (var provider = new LazyFileClassProvider(List.of(input), new BasicClassProvider(ClassLoader.getPlatformClassLoader()));
             var source = new JarFile(input); var out = new JarOutputStream(Files.newOutputStream(Path.of(args[2])))) {
            var manager = new TransformerManager(provider);
            manager.addTransformerPreprocessor(new MixinsTranslator());
            for (JarEntry e : Collections.list(source.entries())) {
                String n = e.getName();
                if (n.startsWith("net/raphimc/viaproxy/injection/mixins/") && n.endsWith(".class") && !n.contains("$"))
                    manager.addTransformer(n.substring(0, n.length()-6).replace('/', '.'));
            }
            // Target transformations can register additional transformations for anonymous
            // helper classes. In an input JAR those helpers may occur before their targets.
            // Complete that dependency discovery before writing any class bytes.
            Map<String, byte[]> changes = new HashMap<>();
            for (int pass = 0; pass < 4; pass++) {
                int added = 0;
                for (JarEntry e : Collections.list(source.entries())) {
                    String n = e.getName();
                    if (!n.endsWith(".class") || n.startsWith("META-INF/versions/") || changes.containsKey(n)) continue;
                    byte[] changed = manager.transform(n.substring(0, n.length()-6).replace('/', '.'), source.getInputStream(e).readAllBytes());
                    if (changed != null) { changes.put(n, changed); added++; }
                }
                if (added == 0) break;
                if (pass == 3) throw new IllegalStateException("Upstream transformation dependencies did not converge");
            }
            transformed = changes.size();
            Set<String> names = new HashSet<>();
            for (JarEntry e : Collections.list(source.entries())) {
                String n = e.getName();
                if (e.isDirectory()) { out.putNextEntry(new JarEntry(n)); out.closeEntry(); names.add(n); continue; }
                if (n.matches("META-INF/[^/]+\\.(SF|RSA|DSA)") || n.equals("META-INF/INDEX.LIST")) continue;
                byte[] data = changes.containsKey(n) ? changes.get(n) : source.getInputStream(e).readAllBytes();
                if (n.equals("net/raphimc/viabedrock/protocol/packet/ClientPlayerPackets.class")) data = patchMotionCorrection(patchMotionVelocity(data));
                if (n.equals("net/raphimc/viabedrock/protocol/storage/ChunkTracker.class")) data = patchCollisionWorld(data);
                if (n.equals("META-INF/MANIFEST.MF")) data = "Manifest-Version: 1.0\r\n\r\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                if (n.equals("log4j2.xml")) data = ("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<Configuration status=\"ERROR\"><Appenders><Console name=\"console\" target=\"SYSTEM_OUT\">"
                        + "<PatternLayout pattern=\"[Bedrock] %level %logger{1}: %msg%n\"/>"
                        + "</Console></Appenders><Loggers><Root level=\"warn\"><AppenderRef ref=\"console\"/>"
                        + "</Root></Loggers></Configuration>").getBytes(java.nio.charset.StandardCharsets.UTF_8);
                out.putNextEntry(new JarEntry(n)); out.write(data); out.closeEntry(); names.add(n);
            }
            try (var files = Files.walk(classes)) {
                for (Path p : files.filter(Files::isRegularFile).toList()) {
                    String n = classes.relativize(p).toString().replace(File.separatorChar, '/');
                    if (!names.add(n)) throw new IllegalStateException("Duplicate runtime class: " + n);
                    out.putNextEntry(new JarEntry(n)); Files.copy(p, out); out.closeEntry();
                }
            }
        }
        System.out.println("Applied upstream compatibility transformations: " + transformed);
    }

    private static byte[] patchMotionVelocity(byte[] bytes) {
        ClassNode c=new ClassNode(); new ClassReader(bytes).accept(c,0);
        String player="net/raphimc/viabedrock/api/model/entity/ClientPlayerEntity";
        String position="net/raphimc/viabedrock/protocol/model/Position3f";
        int patched=0;
        for(MethodNode m:c.methods) {
            boolean input=false,tick=false;
            for(AbstractInsnNode i:m.instructions) if(i instanceof MethodInsnNode call && call.owner.equals(player)) {
                if(call.name.equals("prevInputFlags")) input=true;
                if(call.name.equals("tick")) tick=true;
            }
            if(!input || !tick) continue;
            if((m.access & Opcodes.ACC_STATIC)==0 || !m.desc.equals("(Lcom/viaversion/viaversion/api/protocol/packet/PacketWrapper;)V"))
                throw new IllegalStateException("Unexpected CLIENT_TICK_END handler signature");
            int positions=0;
            for(AbstractInsnNode i:m.instructions.toArray()) if(i instanceof FieldInsnNode f && f.getOpcode()==Opcodes.GETSTATIC
                    && f.owner.equals("net/raphimc/viabedrock/protocol/types/BedrockTypes") && f.name.equals("POSITION_3F")) {
                positions++;
                if(positions!=2) continue; // position, then velocity, then camera orientation
                AbstractInsnNode load=i.getNext(); while(load!=null && load.getOpcode()<0) load=load.getNext();
                if(!(load instanceof VarInsnNode) || load.getOpcode()!=Opcodes.ALOAD) throw new IllegalStateException("Unexpected auth-input velocity source");
                InsnList code=new InsnList(); code.add(new VarInsnNode(Opcodes.ALOAD,0));
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"embedded/bedrock/runtime/MotionWire","velocity",
                        "(L"+position+";Lcom/viaversion/viaversion/api/protocol/packet/PacketWrapper;)L"+position+";",false));
                m.instructions.insert(load,code); patched++;
            }
            if(positions!=3) throw new IllegalStateException("Unexpected auth-input position field count: "+positions);
        }
        if(patched!=1) throw new IllegalStateException("Auth-input velocity hook count: "+patched);
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS); c.accept(writer);
        return writer.toByteArray();
    }
    private static byte[] patchCollisionWorld(byte[] bytes) {
        ClassNode c=new ClassNode();new ClassReader(bytes).accept(c,0);int reset=0,sent=0,changed=0,unload=0;
        String owner="Lnet/raphimc/viabedrock/protocol/storage/ChunkTracker;";
        for(MethodNode m:c.methods) for(AbstractInsnNode n:m.instructions.toArray()) {
            if(n.getOpcode()!=Opcodes.RETURN && n.getOpcode()!=Opcodes.ARETURN) continue;
            InsnList code=new InsnList();code.add(new VarInsnNode(Opcodes.ALOAD,0));String name,desc;
            if(m.name.equals("<init>")) {name="reset";desc="("+owner+")V";reset++;}
            else if(m.name.equals("sendChunk") && m.desc.equals("(II)V")) {
                code.add(new VarInsnNode(Opcodes.ILOAD,1));code.add(new VarInsnNode(Opcodes.ILOAD,2));name="sent";desc="("+owner+"II)V";sent++;
            } else if(m.name.equals("handleBlockChange")) {
                code.add(new VarInsnNode(Opcodes.ALOAD,1));code.add(new VarInsnNode(Opcodes.ILOAD,2));name="changed";desc="("+owner+"Lcom/viaversion/viaversion/api/minecraft/BlockPosition;I)V";changed++;
            } else if(m.name.equals("unloadChunk")) {
                code.add(new VarInsnNode(Opcodes.ALOAD,1));name="unloaded";desc="("+owner+"Lcom/viaversion/viaversion/api/minecraft/ChunkPosition;)V";unload++;
            } else continue;
            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"embedded/bedrock/runtime/CollisionWorld",name,desc,false));m.instructions.insertBefore(n,code);
        }
        if(reset!=1 || sent!=2 || changed!=4 || unload!=1) throw new IllegalStateException("Collision snapshot hook layout changed: "+reset+","+sent+","+changed+","+unload);
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(writer);return writer.toByteArray();
    }
    private static byte[] patchMotionCorrection(byte[] bytes) {
        ClassNode c=new ClassNode();new ClassReader(bytes).accept(c,0);int remembered=0,captured=0;
        for(MethodNode m:c.methods) {
            boolean correction=false;
            for(AbstractInsnNode n:m.instructions) if(n instanceof MethodInsnNode call && call.name.equals("getMovementRewindHistorySize")) correction=true;
            if(!correction) continue;
            int positions=0;
            for(AbstractInsnNode n:m.instructions.toArray()) {
                if(n instanceof FieldInsnNode f && f.getOpcode()==Opcodes.GETSTATIC && f.owner.equals("net/raphimc/viabedrock/protocol/types/BedrockTypes") && f.name.equals("POSITION_3F")) {
                    positions++;if(positions!=2) continue;
                    AbstractInsnNode read=n.getNext();while(read!=null && read.getOpcode()<0) read=read.getNext();
                    if(!(read instanceof MethodInsnNode call) || !call.name.equals("read")) throw new IllegalStateException("Unexpected correction velocity read");
                    m.instructions.insert(read,new MethodInsnNode(Opcodes.INVOKESTATIC,"embedded/bedrock/runtime/MotionWire","rememberCorrection","(Ljava/lang/Object;)Ljava/lang/Object;",false));remembered++;
                }
                if(n instanceof MethodInsnNode call && call.name.equals("writePlayerPositionPacketToClient")) {
                    InsnList code=new InsnList();code.add(new VarInsnNode(Opcodes.ALOAD,0));
                    code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"embedded/bedrock/runtime/MotionWire","captureCorrection","(Lcom/viaversion/viaversion/api/protocol/packet/PacketWrapper;)V",false));
                    m.instructions.insertBefore(n,code);captured++;
                }
            }
        }
        if(remembered!=1 || captured!=1) throw new IllegalStateException("Correction preservation hook missing: "+remembered+","+captured);
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(writer);return writer.toByteArray();
    }
}
