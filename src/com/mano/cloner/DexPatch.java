package com.mano.cloner;

import org.jf.dexlib2.Opcode;
import org.jf.dexlib2.Opcodes;
import org.jf.dexlib2.dexbacked.DexBackedDexFile;
import org.jf.dexlib2.iface.DexFile;
import org.jf.dexlib2.iface.ClassDef;
import org.jf.dexlib2.iface.instruction.Instruction;
import org.jf.dexlib2.iface.instruction.formats.Instruction21c;
import org.jf.dexlib2.iface.instruction.formats.Instruction31c;
import org.jf.dexlib2.iface.instruction.formats.Instruction35c;
import org.jf.dexlib2.iface.reference.FieldReference;
import org.jf.dexlib2.iface.reference.MethodReference;
import org.jf.dexlib2.iface.reference.Reference;
import org.jf.dexlib2.iface.reference.StringReference;
import org.jf.dexlib2.iface.value.EncodedValue;
import org.jf.dexlib2.iface.value.StringEncodedValue;
import org.jf.dexlib2.immutable.instruction.ImmutableInstruction21c;
import org.jf.dexlib2.immutable.instruction.ImmutableInstruction31c;
import org.jf.dexlib2.immutable.instruction.ImmutableInstruction35c;
import org.jf.dexlib2.immutable.ImmutableDexFile;
import org.jf.dexlib2.immutable.reference.ImmutableFieldReference;
import org.jf.dexlib2.immutable.reference.ImmutableMethodReference;
import org.jf.dexlib2.immutable.reference.ImmutableStringReference;
import org.jf.dexlib2.immutable.value.ImmutableStringEncodedValue;
import org.jf.dexlib2.rewriter.DexRewriter;
import org.jf.dexlib2.rewriter.InstructionRewriter;
import org.jf.dexlib2.rewriter.Rewriter;
import org.jf.dexlib2.rewriter.RewriterModule;
import org.jf.dexlib2.rewriter.Rewriters;
import org.jf.dexlib2.writer.io.MemoryDataStore;
import org.jf.dexlib2.writer.pool.DexPool;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Redirects a compiled app's device-identity calls to {@link com.mano.cloner.rt.FakeDevice}.
 * Only the call sites change; the app's own code is untouched otherwise.
 */
public final class DexPatch {

    static final String RT = "Lcom/mano/cloner/rt/FakeDevice;";

    private static final String[][] STATIC_HOOKS = {
            // class, method, params..., return, new name
            {"Landroid/os/Build;", "getSerial", "()Ljava/lang/String;", "getSerial"},
            {"Landroid/provider/Settings$Secure;", "getString", "(Landroid/content/ContentResolver;Ljava/lang/String;)Ljava/lang/String;", "getString"},
            {"Ljava/util/Locale;", "getDefault", "()Ljava/util/Locale;", "getDefault"},
    };

    private static final String[][] INSTANCE_HOOKS = {
            {"Landroid/net/wifi/WifiInfo;", "getMacAddress", "()Ljava/lang/String;", "getMacAddress"},
            {"Landroid/telephony/TelephonyManager;", "getNetworkCountryIso", "()Ljava/lang/String;", "getNetworkCountryIso"},
            {"Landroid/telephony/TelephonyManager;", "getSimCountryIso", "()Ljava/lang/String;", "getSimCountryIso"},
            {"Ljava/net/NetworkInterface;", "getHardwareAddress", "()[B", "getHardwareAddress"},
    };

    private static final String[] BUILD_FIELDS = {"SERIAL", "MODEL", "BRAND", "MANUFACTURER",
            "DEVICE", "PRODUCT", "HARDWARE", "BOARD"};

    private DexPatch() { }

    public static int hits;

    /** Returns the patched dex, or null when nothing matched. */
    public static byte[] patch(byte[] dex, int api) throws Exception {
        return patch(dex, api, null);
    }

    /**
     * @param extra classes to add to the same dex (the identity helper), or null
     */
    public static byte[] patch(byte[] dex, int api, Collection<? extends ClassDef> extra) throws Exception {
        Opcodes opcodes = opcodesFor(dex, api);
        DexFile in = new DexBackedDexFile(opcodes, dex);
        final int[] count = {0};

        RewriterModule module = new RewriterModule() {
            @Override
            public Rewriter<MethodReference> getMethodReferenceRewriter(Rewriters rw) {
                final Rewriter<MethodReference> base = super.getMethodReferenceRewriter(rw);
                return new Rewriter<MethodReference>() {
                    @Override
                    public MethodReference rewrite(MethodReference r) {
                        MethodReference mapped = mapStatic(r);
                        if (mapped != null) {
                            count[0]++;
                            return mapped;
                        }
                        return base.rewrite(r);
                    }
                };
            }

            @Override
            public Rewriter<FieldReference> getFieldReferenceRewriter(Rewriters rw) {
                final Rewriter<FieldReference> base = super.getFieldReferenceRewriter(rw);
                return new Rewriter<FieldReference>() {
                    @Override
                    public FieldReference rewrite(FieldReference r) {
                        FieldReference mapped = mapField(r);
                        if (mapped != null) {
                            count[0]++;
                            return mapped;
                        }
                        return base.rewrite(r);
                    }
                };
            }

            @Override
            public Rewriter<Instruction> getInstructionRewriter(Rewriters rw) {
                return new InstructionRewriter(rw) {
                    @Override
                    public Instruction rewrite(Instruction insn) {
                        Instruction mapped = super.rewrite(insn);
                        if (!(mapped instanceof Instruction35c)) return mapped;
                        Instruction35c i = (Instruction35c) mapped;
                        if (!(i.getReference() instanceof MethodReference)) return mapped;
                        MethodReference target = mapInstance((MethodReference) i.getReference());
                        if (target == null) return mapped;
                        count[0]++;
                        return new ImmutableInstruction35c(Opcode.INVOKE_STATIC, i.getRegisterCount(),
                                i.getRegisterC(), i.getRegisterD(), i.getRegisterE(), i.getRegisterF(),
                                i.getRegisterG(), target);
                    }
                };
            }
        };

        DexFile out = new DexRewriter(module).getDexFileRewriter().rewrite(in);
        // The rewritten file is lazy: the call sites are visited while the pool writes them out.
        MemoryDataStore store = new MemoryDataStore();
        DexPool.writeTo(store, out);
        if (count[0] == 0) return null;
        hits += count[0];
        if (extra == null || extra.isEmpty()) return store.getData();
        // Same dex, plus the identity helper: a single-dex app loads it without any multidex support.
        List<ClassDef> all = new ArrayList<>();
        for (ClassDef cd : out.getClasses()) all.add(cd);
        all.addAll(extra);
        MemoryDataStore merged = new MemoryDataStore();
        DexPool.writeTo(merged, new ImmutableDexFile(opcodes, all));
        return merged.getData();
    }

    /** Reads the classes of a dex file, so they can be added to another one. */
    public static List<ClassDef> classesOf(byte[] dex) {
        List<ClassDef> out = new ArrayList<>();
        for (ClassDef cd : new DexBackedDexFile(opcodesFor(dex, 21), dex).getClasses()) out.add(cd);
        return out;
    }

    /**
     * Fills the identity helper's values: every placeholder string inside the dex becomes the value
     * مُستنسِخ generated for this space. An empty value blanks the field, so the helper falls back to
     * the phone's real value.
     */
    public static byte[] bake(byte[] dex, final Map<String, String> values) throws Exception {
        Opcodes opcodes = opcodesFor(dex, 21);
        DexFile in = new DexBackedDexFile(opcodes, dex);
        RewriterModule module = new RewriterModule() {
            /** The helper keeps its values as static field initial values: that is where they get replaced. */
            @Override
            public Rewriter<EncodedValue> getEncodedValueRewriter(Rewriters rw) {
                final Rewriter<EncodedValue> base = super.getEncodedValueRewriter(rw);
                return new Rewriter<EncodedValue>() {
                    @Override
                    public EncodedValue rewrite(EncodedValue v) {
                        EncodedValue e = base == null ? v : base.rewrite(v);
                        if (e instanceof StringEncodedValue) {
                            String rep = values.get(((StringEncodedValue) e).getValue());
                            if (rep != null) return new ImmutableStringEncodedValue(rep);
                        }
                        return e;
                    }
                };
            }

            @Override
            public Rewriter<Instruction> getInstructionRewriter(Rewriters rw) {
                final Rewriter<Instruction> base = super.getInstructionRewriter(rw);
                return new Rewriter<Instruction>() {
                    @Override
                    public Instruction rewrite(Instruction insn) {
                        Instruction i = base.rewrite(insn);
                        String s = null;
                        int reg = -1;
                        if (i instanceof Instruction21c && i.getOpcode() == Opcode.CONST_STRING) {
                            Reference r = ((Instruction21c) i).getReference();
                            if (r instanceof StringReference) {
                                s = ((StringReference) r).getString();
                                reg = ((Instruction21c) i).getRegisterA();
                            }
                        } else if (i instanceof Instruction31c && i.getOpcode() == Opcode.CONST_STRING_JUMBO) {
                            Reference r = ((Instruction31c) i).getReference();
                            if (r instanceof StringReference) {
                                s = ((StringReference) r).getString();
                                reg = ((Instruction31c) i).getRegisterA();
                            }
                        }
                        if (s == null) return i;
                        String v = values.get(s);
                        if (v == null) return i;
                        if (i instanceof Instruction21c) {
                            return new ImmutableInstruction21c(Opcode.CONST_STRING, reg, new ImmutableStringReference(v));
                        }
                        return new ImmutableInstruction31c(Opcode.CONST_STRING_JUMBO, reg, new ImmutableStringReference(v));
                    }
                };
            }
        };
        DexFile out = new DexRewriter(module).getDexFileRewriter().rewrite(in);
        MemoryDataStore store = new MemoryDataStore();
        DexPool.writeTo(store, out);
        return store.getData();
    }

    /** Keep the dex format version the app already used, so older devices still accept it. */
    private static Opcodes opcodesFor(byte[] dex, int api) {
        try {
            if (dex.length > 8 && dex[0] == 'd' && dex[1] == 'e' && dex[2] == 'x') {
                int v = Integer.parseInt(new String(dex, 4, 3, "US-ASCII"));
                return Opcodes.forDexVersion(v);
            }
        } catch (Throwable ignored) {
        }
        return Opcodes.forApi(api);
    }

    private static MethodReference mapStatic(MethodReference r) {
        for (String[] h : STATIC_HOOKS) {
            if (!h[0].equals(r.getDefiningClass()) || !h[1].equals(r.getName())) continue;
            String proto = h[2];
            List<String> params = paramsOf(proto);
            String ret = proto.substring(proto.indexOf(')') + 1);
            if (!ret.equals(r.getReturnType())) continue;
            if (!sameParams(params, r.getParameterTypes())) continue;
            return new ImmutableMethodReference(RT, h[3], params, ret);
        }
        return null;
    }

    private static MethodReference mapInstance(MethodReference r) {
        for (String[] h : INSTANCE_HOOKS) {
            if (!h[0].equals(r.getDefiningClass()) || !h[1].equals(r.getName())) continue;
            String proto = h[2];
            String ret = proto.substring(proto.indexOf(')') + 1);
            if (!ret.equals(r.getReturnType())) continue;
            List<String> params = new ArrayList<>();
            params.add(h[0]);
            for (CharSequence cs : r.getParameterTypes()) params.add(cs.toString());
            return new ImmutableMethodReference(RT, h[3], params, ret);
        }
        return null;
    }

    private static FieldReference mapField(FieldReference r) {
        if (!"Landroid/os/Build;".equals(r.getDefiningClass())) return null;
        if (!"Ljava/lang/String;".equals(r.getType())) return null;
        for (String f : BUILD_FIELDS) {
            if (f.equals(r.getName())) return new ImmutableFieldReference(RT, f, "Ljava/lang/String;");
        }
        return null;
    }

    private static boolean sameParams(List<String> a, List<? extends CharSequence> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).equals(b.get(i).toString())) return false;
        }
        return true;
    }

    private static List<String> paramsOf(String proto) {
        List<String> out = new ArrayList<>();
        String body = proto.substring(1, proto.indexOf(')'));
        int i = 0;
        while (i < body.length()) {
            int start = i;
            while (body.charAt(i) == '[') i++;
            if (body.charAt(i) == 'L') {
                i = body.indexOf(';', i) + 1;
            } else {
                i++;
            }
            out.add(body.substring(start, i));
        }
        return out;
    }
}
