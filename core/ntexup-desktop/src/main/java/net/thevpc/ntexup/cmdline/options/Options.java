package net.thevpc.ntexup.cmdline.options;

import net.thevpc.nuts.util.NIllegalArgumentException;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.text.NMsg;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Options {
    public List<ActionOptions> actionOptions = new ArrayList<>();
    public Map<String,String> vars=new LinkedHashMap<>();
    /**
     * git provider preference: {@code "jgit"} (default) or {@code "system"}. May be null.
     */
    public String gitProvider;
    /**
     * the one document (file, project folder or git url) every target of the command
     * renders ({@code -i}) ; null = current folder
     */
    public NPath source;
    /** also fail (exit code 1) when warnings were logged, not only errors */
    public boolean strict;
    /** write the diagnostics report (json) to this file */
    public NPath diagnosticsFile;
    /** problems found while parsing (deprecated forms, unused options), logged before running */
    public List<NMsg> parseWarnings = new ArrayList<>();

    public boolean isEmpty(){
        return actionOptions.isEmpty();
    }

    public void setSource(NPath path) {
        if (source != null && !source.normalize().toAbsolute().equals(path.normalize().toAbsolute())) {
            throw new NIllegalArgumentException(NMsg.ofC(
                    "ntexup takes one source per command : already have '%s', got '%s' ; run ntexup once per document", source, path));
        }
        source = path;
    }

    public NPath sourceOrCurrentFolder() {
        return source == null ? NPath.ofUserDirectory() : source;
    }

    /**
     * the render targets, in command line order
     */
    public List<GenerateActionOptions> targets() {
        List<GenerateActionOptions> all = new ArrayList<>();
        for (ActionOptions actionOption : actionOptions) {
            if (actionOption instanceof GenerateActionOptions) {
                all.add((GenerateActionOptions) actionOption);
            }
        }
        return all;
    }

    public <T extends ActionOptions> T get(Class<T> cls){
        for (ActionOptions actionOption : actionOptions) {
            if(actionOption.getClass().equals(cls)) {
                return (T) actionOption;
            }
        }
        return null;
    }

    public boolean contains(Action cls){
        for (ActionOptions actionOption : actionOptions) {
            if(actionOption.action==cls) {
                return true;
            }
        }
        return false;
    }

    public <T extends ActionOptions> T getOrCreate(Class<T> cls){
        for (ActionOptions actionOption : actionOptions) {
            if(actionOption.getClass().equals(cls)) {
                return (T) actionOption;
            }
        }
        T t = null;
        try {
            t = cls.getConstructor().newInstance();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        actionOptions.add(t);
        return t;
    }


}
