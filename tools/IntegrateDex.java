import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.Label;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11n;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21t;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Wires the Java overlay into the recovered app entry points. */
public final class IntegrateDex {
    private static final String APP = "Lcom/mokui/buplife/";
    private static final String HOMEWORK_PACKAGE = APP + "homework/";
    private static final String TAB = HOMEWORK_PACKAGE + "HomeworkTab;";
    private static final String FLOW = HOMEWORK_PACKAGE + "HomeworkFlow;";
    private static final String HOMEWORK = HOMEWORK_PACKAGE + "Homework;";
    private static final String AGENDA = APP + "agenda/AgendaTab;";
    private static final String AGENDA_REMINDER = APP + "agenda/EventReminderScheduler;";
    private static final String LEDGER = APP + "ledger/LedgerTab;";
    private static final String TIMETABLE = APP + "timetable/TimetableTab;";
    private static final String TIMETABLE_MODEL = APP + "timetable/model/Timetable;";
    private static final String TIMETABLE_WORKER = APP + "timetable/sync/SyncWorker;";
    private static final String PERSONAL_TIMETABLE = APP + "campus/CampusTimetableSync;";
    private static final String APP_ACTIVITY = APP + "AppActivity;";
    private static final String COURSE = HOMEWORK_PACKAGE + "CourseCenter;";
    private static final String HUB = APP + "life/LifeHub;";
    private static final String ACTIVITY = "Landroid/app/Activity;";
    private static final String VIEW = "Landroid/view/View;";
    private static final String CONTEXT = "Landroid/content/Context;";
    private static final String BUILDER = "Landroid/app/AlertDialog$Builder;";
    private static final String MENU = "Landroid/widget/PopupMenu;";
    private static final String LINEAR_LAYOUT = "Landroid/widget/LinearLayout;";
    private static final String SET_EDITOR_VIEW = "Landroid/app/AlertDialog$Builder;"
            + "->setView(Landroid/view/View;)Landroid/app/AlertDialog$Builder;";
    private static final ImmutableFieldReference HOST = new ImmutableFieldReference(
            "Lcom/mokui/buplife/core/Tab;", "host", "Lcom/mokui/buplife/AppActivity;");
    private static final Set<String> hooks = new HashSet<>();

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            throw new IllegalArgumentException("Usage: IntegrateDex original.apk overlay.dex merged.dex");
        }
        DexFile original = DexFileFactory.loadDexFile(new File(args[0]), null);
        DexFile overlay = DexFileFactory.loadDexFile(new File(args[1]), null);
        DexPool result = new DexPool(original.getOpcodes());
        Set<String> types = new HashSet<>();
        int changed = 0;

        for (ClassDef type : original.getClasses()) {
            types.add(type.getType());
            ClassDef integrated = wire(type);
            result.internClass(integrated);
            changed += integrated == type ? 0 : 1;
        }
        if (changed != 7) {
            throw new IllegalStateException("Expected seven original app classes to be integrated, found " + changed);
        }
        Set<String> methods = new HashSet<>();
        for (ClassDef type : overlay.getClasses()) {
            if (!type.getType().startsWith(APP) || !types.add(type.getType())) {
                throw new IllegalStateException("Unexpected overlay class: " + type.getType());
            }
            for (Method method : type.getMethods()) {
                methods.add(method.toString());
            }
            result.internClass(type);
        }
        Set<String> missing = new HashSet<>(hooks);
        missing.removeAll(methods);
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Missing overlay entry points: " + missing);
        }

        File output = new File(args[2]);
        if (!output.createNewFile()) {
            throw new IOException("Output already exists: " + output);
        }
        FileDataStore data = new FileDataStore(output);
        try {
            result.writeTo(data);
        } finally {
            data.close();
        }
        Set<String> writtenTypes = new HashSet<>();
        for (ClassDef type : DexFileFactory.loadDexFile(output, null).getClasses()) {
            writtenTypes.add(type.getType());
        }
        if (!writtenTypes.equals(types)) {
            throw new IllegalStateException("Merged DEX class list changed unexpectedly");
        }
        System.out.printf("DEX verified: %d original classes (%d integrated), %d overlay classes%n",
                original.getClasses().size(), changed, overlay.getClasses().size());
    }

    private static ClassDef wire(ClassDef tab) {
        String type = tab.getType();
        if (!Arrays.asList(TAB, AGENDA, AGENDA_REMINDER, LEDGER, TIMETABLE, TIMETABLE_WORKER, APP_ACTIVITY).contains(type)) {
            return tab;
        }
        List<Method> methods = new ArrayList<>();
        int changed = 0;
        for (Method method : tab.getMethods()) {
            MethodImplementation impl = wireMethod(type, method);
            if (impl == null) {
                methods.add(method);
                continue;
            }
            changed++;
            methods.add(new ImmutableMethod(method.getDefiningClass(), method.getName(),
                    method.getParameters(), method.getReturnType(), method.getAccessFlags(),
                    method.getAnnotations(), method.getHiddenApiRestrictions(), impl));
        }
        int expected;
        switch (type) {
            case TAB: expected = 5; break;
            case APP_ACTIVITY: expected = 4; break;
            case TIMETABLE: expected = 5; break;
            case TIMETABLE_WORKER: expected = 2; break;
            default: expected = 1;
        }
        if (changed != expected) {
            throw new IllegalStateException("Expected " + expected + " integrated methods in " + type + ": " + changed);
        }
        if (TIMETABLE.equals(type)) {
            methods.add(reloadTimetable(methods));
            methods.add(copyOriginal(tab, "openSync", "openLegacySync"));
        }
        if (TIMETABLE_WORKER.equals(type)) {
            methods.add(copyOriginal(tab, "apply", "applyLegacyUnchecked"));
        }
        return new ImmutableClassDef(tab.getType(), tab.getAccessFlags(), tab.getSuperclass(),
                tab.getInterfaces(), tab.getSourceFile(), tab.getAnnotations(), tab.getFields(), methods);
    }

    private static Method copyOriginal(ClassDef from, String oldName, String newName) {
        for (Method method : from.getMethods()) {
            if (oldName.equals(method.getName())) {
                return new ImmutableMethod(from.getType(), newName, method.getParameters(), method.getReturnType(),
                        method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(),
                        method.getImplementation());
            }
        }
        throw new IllegalStateException("Missing recovered method " + oldName + " in " + from.getType());
    }

    private static Method reloadTimetable(List<Method> methods) {
        ImmutableMethodReference reload = new ImmutableMethodReference(TIMETABLE, "reloadFromStore",
                Collections.emptyList(), "V");
        if (methods.stream().noneMatch(method -> method.toString().equals(reload.toString()))) {
            throw new IllegalStateException("Missing recovered timetable reload method");
        }
        MutableMethodImplementation code = new MutableMethodImplementation(1);
        code.addInstruction(new BuilderInstruction35c(Opcode.INVOKE_DIRECT, 1, 0, 0, 0, 0, 0, reload));
        code.addInstruction(new BuilderInstruction10x(Opcode.RETURN_VOID));
        return new ImmutableMethod(TIMETABLE, "reloadFromLife", Collections.emptyList(), "V",
                AccessFlags.PUBLIC.getValue(), Collections.emptySet(), Collections.emptySet(), code);
    }

    private static MethodImplementation wireMethod(String type, Method method) {
        MethodImplementation impl = method.getImplementation();
        String name = method.getName();
        if (TAB.equals(type)) {
            switch (name) {
                case "syncNow": return delegateToFlow(0, "sync");
                case "showAccountDialog": return delegateToFlow(1, "account");
                case "showEditor": return addDetailButton(impl);
                case "onDestroy": return addCleanup(impl);
                case "buildHeader": return wrapView(impl, "homeworkHeader");
                default: return null;
            }
        }
        if (AGENDA.equals(type) && "buildHeader".equals(name)) {
            return wrapView(impl, "agendaHeader");
        }
        if (LEDGER.equals(type) && "buildSwitchRow".equals(name)) {
            return wrapView(impl, "ledgerHeader");
        }
        if (TIMETABLE.equals(type) && "openSync".equals(name)) {
            MutableMethodImplementation code = new MutableMethodImplementation(2);
            code.addInstruction(loadHost(0, 1));
            code.addInstruction(call(HUB, "openTimetableSync", "V", new String[]{ACTIVITY}, 0));
            code.addInstruction(new BuilderInstruction10x(Opcode.RETURN_VOID));
            return code;
        }
        if (TIMETABLE.equals(type) && "onCreateView".equals(name)) {
            return wrapView(impl, "timetableView", 2);
        }
        if (TIMETABLE.equals(type) && "maybeAutoSync".equals(name)) {
            return guardLegacyWorker(impl, true);
        }
        if (TIMETABLE_WORKER.equals(type) && "runOnce".equals(name)) {
            return guardLegacyWorker(impl, false);
        }
        if (TIMETABLE_WORKER.equals(type) && "apply".equals(name)) {
            MutableMethodImplementation code = new MutableMethodImplementation(2);
            code.addInstruction(call(PERSONAL_TIMETABLE, "applyLegacy", "V",
                    new String[]{CONTEXT, TIMETABLE_MODEL}, 0, 1));
            code.addInstruction(new BuilderInstruction10x(Opcode.RETURN_VOID));
            return code;
        }
        if (TIMETABLE.equals(type) && "showMenu".equals(name)) {
            MutableMethodImplementation code = new MutableMethodImplementation(impl);
            int anchor = referenceIndex(code, MENU + "->show()V");
            int popup = ((Instruction35c) code.getInstructions().get(anchor)).getRegisterC();
            code.addInstruction(anchor, loadHost(1, code.getRegisterCount() - 2));
            code.addInstruction(anchor + 1, call(HUB, "timetableMenu", "V", new String[]{ACTIVITY, MENU}, 1, popup));
            return code;
        }
        if (TIMETABLE.equals(type) && "showCourseDetail".equals(name)) {
            MutableMethodImplementation code = new MutableMethodImplementation(impl);
            int anchor = referenceIndex(code, BUILDER + "->setTitle(Ljava/lang/CharSequence;)" + BUILDER);
            if (code.getRegisterCount() != 8) {
                throw new IllegalStateException("Course detail registers changed");
            }
            code.addInstruction(anchor, call(HUB, "courseDetail", "V",
                    new String[]{ACTIVITY, BUILDER, "Ljava/lang/String;"}, 2, 1, 7));
            return code;
        }
        if (APP_ACTIVITY.equals(type) && "onActivityResult".equals(name)) {
            MutableMethodImplementation code = new MutableMethodImplementation(impl);
            int self = code.getRegisterCount() - 4;
            code.addInstruction(1, call(HUB, "activityResult", "V",
                    new String[]{ACTIVITY, "I", "I", "Landroid/content/Intent;"}, self, self + 1, self + 2, self + 3));
            return code;
        }
        if (APP_ACTIVITY.equals(type) && "onCreate".equals(name)) {
            MutableMethodImplementation code = new MutableMethodImplementation(impl);
            int content = referenceIndex(code, APP_ACTIVITY + "->setContentView(" + VIEW + ")V");
            Instruction35c setContent = (Instruction35c) code.getInstructions().get(content);
            code.addInstruction(content, call(HUB, "installAccountEntry", "V", new String[]{ACTIVITY, LINEAR_LAYOUT},
                    setContent.getRegisterC(), setContent.getRegisterD()));
            int anchor = referenceIndex(code, APP_ACTIVITY + "->indexOfTab(Ljava/lang/String;)I");
            int self = code.getRegisterCount() - 2;
            int index = self + 1;
            Instruction store = code.getInstructions().get(anchor + 1);
            if (store.getOpcode() != Opcode.MOVE_RESULT || ((OneRegisterInstruction) store).getRegisterA() != index) {
                throw new IllegalStateException("Unexpected starting tab register");
            }
            code.addInstruction(anchor + 2, call(HUB, "startingTab", "I", new String[]{ACTIVITY, "I"}, self, index));
            code.addInstruction(anchor + 3, new BuilderInstruction11x(Opcode.MOVE_RESULT, index));
            return code;
        }
        if (APP_ACTIVITY.equals(type) && "onDestroy".equals(name)) {
            return prepend(impl, COURSE, "destroy", ACTIVITY);
        }
        if (APP_ACTIVITY.equals(type) && "onResume".equals(name)) {
            MutableMethodImplementation code = new MutableMethodImplementation(impl);
            code.addInstruction(1, call(PERSONAL_TIMETABLE, "onForeground", "V", new String[]{ACTIVITY},
                    code.getRegisterCount() - 1));
            return code;
        }
        if (AGENDA_REMINDER.equals(type) && "refresh".equals(name)) {
            return prepend(impl, HUB, "refreshLocalPlans", CONTEXT);
        }
        return null;
    }

    private static MethodImplementation guardLegacyWorker(MethodImplementation impl, boolean fromTab) {
        MutableMethodImplementation code = new MutableMethodImplementation(impl);
        Label legacy = code.newLabelForIndex(0);
        int self = code.getRegisterCount() - 1;
        int index = 0;
        if (fromTab) {
            code.addInstruction(index++, loadHost(0, self));
            code.addInstruction(index++, call(PERSONAL_TIMETABLE, "onForeground", "V", new String[]{ACTIVITY}, 0));
        }
        code.addInstruction(index++, call(PERSONAL_TIMETABLE, "avoidsLegacyAutoSync", "Z",
                new String[]{CONTEXT}, fromTab ? 0 : self));
        code.addInstruction(index++, new BuilderInstruction11x(Opcode.MOVE_RESULT, 0));
        code.addInstruction(index++, new BuilderInstruction21t(Opcode.IF_EQZ, 0, legacy));
        if (fromTab) {
            code.addInstruction(index, new BuilderInstruction10x(Opcode.RETURN_VOID));
        } else {
            code.addInstruction(index++, new BuilderInstruction11n(Opcode.CONST_4, 0, -1));
            code.addInstruction(index, new BuilderInstruction11x(Opcode.RETURN, 0));
        }
        return code;
    }

    private static MethodImplementation prepend(MethodImplementation impl, String owner, String name, String type) {
        MutableMethodImplementation code = new MutableMethodImplementation(impl);
        code.addInstruction(0, call(owner, name, "V", new String[]{type}, code.getRegisterCount() - 1));
        return code;
    }

    private static MethodImplementation wrapView(MethodImplementation impl, String name) {
        return wrapView(impl, name, 1);
    }

    private static MethodImplementation wrapView(MethodImplementation impl, String name, int parameterRegisters) {
        MutableMethodImplementation code = new MutableMethodImplementation(impl);
        int last = code.getInstructions().size() - 1;
        Instruction original = code.getInstructions().get(last);
        if (original.getOpcode() != Opcode.RETURN_OBJECT) {
            throw new IllegalStateException("Expected a view return for " + name);
        }
        int view = ((OneRegisterInstruction) original).getRegisterA();
        int host = view == 0 ? 1 : 0;
        code.replaceInstruction(last, loadHost(host, code.getRegisterCount() - parameterRegisters));
        code.addInstruction(call(HUB, name, VIEW, new String[]{ACTIVITY, VIEW}, host, view));
        code.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, view));
        code.addInstruction(new BuilderInstruction11x(Opcode.RETURN_OBJECT, view));
        return code;
    }

    private static int referenceIndex(MutableMethodImplementation code, String signature) {
        int index = -1;
        for (int i = 0; i < code.getInstructions().size(); i++) {
            Instruction candidate = code.getInstructions().get(i);
            if (candidate instanceof ReferenceInstruction && signature.equals(
                    ((ReferenceInstruction) candidate).getReference().toString())) {
                if (index >= 0) {
                    throw new IllegalStateException("Multiple bytecode matches for " + signature);
                }
                index = i;
            }
        }
        if (index < 0) {
            throw new IllegalStateException("Missing bytecode reference " + signature);
        }
        return index;
    }

    private static MethodImplementation delegateToFlow(int originalParameters, String entryPoint) {
        MutableMethodImplementation code = new MutableMethodImplementation(2 + originalParameters);
        code.addInstruction(loadHost(0, 1));
        code.addInstruction(call(FLOW, entryPoint, "V", new String[]{TAB, ACTIVITY}, 1, 0));
        code.addInstruction(new BuilderInstruction10x(Opcode.RETURN_VOID));
        return code;
    }

    private static MethodImplementation addDetailButton(MethodImplementation original) {
        MutableMethodImplementation code = new MutableMethodImplementation(original);
        int setViewIndex = -1;
        List<? extends Instruction> instructions = code.getInstructions();
        for (int i = 0; i < instructions.size(); i++) {
            Instruction candidate = instructions.get(i);
            if (candidate instanceof ReferenceInstruction && SET_EDITOR_VIEW.equals(
                    ((ReferenceInstruction) candidate).getReference().toString())) {
                if (setViewIndex >= 0 || !(candidate instanceof Instruction35c)
                        || ((Instruction35c) candidate).getRegisterD() != 6) {
                    throw new IllegalStateException("Unexpected homework editor layout");
                }
                setViewIndex = i;
            }
        }
        if (code.getRegisterCount() != 20 || setViewIndex < 0) {
            throw new IllegalStateException("Missing homework editor layout");
        }
        // v0 is the alert builder, v6 is the form, v9 is the tab, and v10 is the item.
        // v2 is overwritten by the immediately following setNegativeButton setup.
        code.addInstruction(setViewIndex, loadHost(2, 9));
        code.addInstruction(setViewIndex + 1, call(FLOW, "addDetailButton", "V",
                new String[]{LINEAR_LAYOUT, ACTIVITY, HOMEWORK}, 6, 2, 10));
        return code;
    }

    private static MethodImplementation addCleanup(MethodImplementation original) {
        MutableMethodImplementation code = new MutableMethodImplementation(original);
        if (code.getRegisterCount() != 2) {
            throw new IllegalStateException("Unexpected HomeworkTab.onDestroy registers");
        }
        code.addInstruction(0, loadHost(0, 1));
        code.addInstruction(1, call(FLOW, "destroy", "V", new String[]{ACTIVITY}, 0));
        return code;
    }

    private static BuilderInstruction22c loadHost(int target, int tab) {
        return new BuilderInstruction22c(Opcode.IGET_OBJECT, target, tab, HOST);
    }

    private static BuilderInstruction35c call(String owner, String name, String result, String[] parameters,
                                                int... registers) {
        if (registers.length != parameters.length || registers.length > 5) {
            throw new IllegalArgumentException("Wrong register count for " + name);
        }
        int[] args = Arrays.copyOf(registers, 5);
        ImmutableMethodReference method = new ImmutableMethodReference(owner, name, Arrays.asList(parameters), result);
        hooks.add(method.toString());
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC, registers.length, args[0], args[1],
                args[2], args[3], args[4], method);
    }
}
