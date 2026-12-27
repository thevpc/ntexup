package net.thevpc.ntexup.engine.parser;

import net.thevpc.ntexup.api.document.NTxDocumentFactory;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.eval.NTxResolutionContext;
import net.thevpc.ntexup.api.parser.*;
import net.thevpc.ntexup.api.util.NTxUtils;
import net.thevpc.ntexup.engine.parser.ctrlnodes.*;
import net.thevpc.ntexup.engine.util.ToElementHelper;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.document.node.*;
import net.thevpc.nuts.concurrent.NScoredCallable;
import net.thevpc.nuts.elem.*;
import net.thevpc.nuts.util.NBlankable;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.nuts.util.NOptional;


import java.util.Collections;
import java.util.List;

public abstract class NTxNodeParserBase implements NTxNodeParser {

    private String id;
    private String[] aliases;
    private boolean container;
    private NTxEngine engine;
    private String nodeId;

    public NTxNodeParserBase(boolean container, String id, String... aliases) {
        this.id = id;
        this.aliases = aliases;
        this.container = container;
    }

    public String getNodeId() {
        return nodeId;
    }

    public void setNodeId(String nodeId) {
        this.nodeId = nodeId;
    }

    public NTxEngine engine() {
        return engine;
    }

    public void init(NTxEngine engine) {
        this.engine = engine;
    }

    public boolean isContainer() {
        return container;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String[] aliases() {
        return aliases;
    }

    protected void processImplicitStyles(NTxArgumentReader info) {

    }

    protected boolean isAcceptableArgKeyPair(String s) {
        return false;
    }

    protected boolean processArgument(NTxArgumentReader info) {
        return defaultProcessArgument(info);
    }

    public boolean defaultProcessArgument(NTxArgumentReader info) {
        NElement e = info.peek();
        if (e != null) {
            if (e.isNamedPair()) {
                NPairElement p = e.asPair().get();
                String sid = NTxUtils.uid(p.key().asStringValue().get());
                if ("role".equals(sid) && !NTxParserUtils.isCommonStyleProperty(sid)) {
                    // role was removed: a class does the same, and is written before the component
                    String name = NTxValue.of(p.value()).asStringOrName().orElse("name");
                    info.parseContext().log(NMsg.ofC("`role: %s` is no longer supported; write `@%s` before the component instead", name, name).asSevere(), info.source());
                    info.read();
                    return true;
                }
                if (NTxParserUtils.isCommonStyleProperty(sid)) {
                    info.node().setProperty(sid, NTxUtils.addCompilerDeclarationPath(p.value(), info.source()));
                    info.read();
                    return true;
                }
            } else if (e.isName()) {
                String sid = NTxUtils.uid(e.asStringValue().get());
                if (NTxParserUtils.isCommonStyleProperty(sid)) {
                    info.node().setProperty(sid, NTxUtils.addCompilerDeclarationPath(NElement.ofTrue(), info.source()));
                    info.read();
                    return true;
                }
            }
        }
        return false;
    }

    protected boolean isAncestorScene3D(NTxNode p0) {
        NTxItem p = p0;
        while (p != null) {
            if (p instanceof NTxNode) {
                if (NTxNodeType.SCENE3D.equals(((NTxNode) p).type())) {
                    return true;
                }
            }
            p = p.parent();
        }
        return false;
    }

    protected String acceptTypeName(NElement e) {
        switch (e.type()) {
            case NAME: {
                if (acceptTypeName(e.asStringValue().get())) {
                    return e.asStringValue().get();
                }
                break;
            }
            case NAMED_TUPLE: {
                NTupleElement uplet = e.asTuple().get();
                if (acceptTypeName(uplet.name().orNull())) {
                    return uplet.name().orNull();
                }
                break;
            }
            case FULL_OBJECT:
            case NAMED_OBJECT: {
                NObjectElement h = e.toObject().get();
                if (acceptTypeName(h.name().orNull())) {
                    return h.name().orNull();
                }
                break;
            }
            case FULL_ARRAY:
            case NAMED_ARRAY: {
                NArrayElement h = e.toArray().get();
                if (acceptTypeName(h.name().orNull())) {
                    return h.name().orNull();
                }
                break;
            }
        }
        return null;
    }

    private boolean acceptTypeName(String id) {
        String oid = NTxUtils.uid(id);
        if (id.equals(oid)) {
            return true;
        }
        for (String s : aliases()) {
            if (s.equals(oid)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public NScoredCallable<NTxItem> parseNode(NTxResolutionContext context) {
        NElement e = context.element();

        String s = acceptTypeName(e);
        if (s != null) {
            return NScoredCallable.ofValid(
                    () -> {
                        NOptional<NTxItem> o = parseItem(s, e, context);
                        if (!o.isPresent()) {
                            return parseItem(s, e, context).get();
                        }
                        return o.get();
                    }
            );
        }
        //context.messages().addError(NMsg.ofC("invalid %s : %s", id(), e), context.source());
        return NScoredCallable.ofInvalid(() -> NMsg.ofC("invalid %s : %s", id(), e));
    }

    public String resolveEffectiveId(String id) {
        String nId = getNodeId();
        if (!NBlankable.isBlank(nId)) {
            return NTxUtils.uid(nId);
        }
        return NTxUtils.uid(id);
    }

    public void onStartParsingItem(String id, NTxNode p, NElement element, NTxResolutionContext context) {

    }

    public void onFinishParsingItem(NTxAllArgumentReader info) {

    }

    protected boolean processArgumentAsCommonStyleProperty(NTxArgumentReader info) {
        NElement currentArg = info.peek();
        if (NTxParserUtils.isCommonStyleProperty(info.getId())) {
            NTxValue es = NTxValue.of(currentArg);
            if (es.isFunction()) {
                info.parseContext().log(NMsg.ofC("[%s] invalid argument %s. did you mean %s:%s ?",
                        info.parseContext().source(),
                        currentArg,
                        es.name(), NElement.ofTuple(es.args().toArray(new NElement[0]))
                ).asSevere(), info.parseContext().source());
                // empty result
                return false;
            }
            info.parseContext().log(NMsg.ofC("[%s] invalid argument %s in : %s", info.parseContext().source(), currentArg, info.element()).asSevere(), info.parseContext().source());
            return false;
        } else {
            info.parseContext().log(NMsg.ofC("[%s] invalid argument %s in : %s", NTxUtils.shortName(info.parseContext().source()), NTxUtils.snippet(currentArg), NTxUtils.snippet(info.element())).asSevere(), info.parseContext().source());
            return false;
        }
    }

    protected void processArguments(NTxArgumentReader info) {
        while (!info.isEmpty()) {
            int before = info.availableCount();
            boolean b = processArgument(info);
            int after = info.availableCount();
            if (b) {
                if (after == before) {
                    processArgument(info);
                    NElement skipped = info.peek();
                    engine().log().log(NMsg.ofC("process arg is buggy, skipped %s...", NTxUtils.snippet(skipped)));
                    info.read();
                }
            } else {
                if (!processArgumentAsCommonStyleProperty(info)) {
                    NElement skipped = info.peek();
                    engine().log().log(NMsg.ofC("[%s] invalid argument %s", id,

                                    NTxUtils.snippet(skipped)
                            ).asSevere(), info.source()
                    );
                    info.read();
                }
            }
        }
    }

    public NOptional<NTxItem> parseItem(String id, NElement element, NTxResolutionContext context) {
        NTxDocumentFactory f = context.documentFactory();
        switch (element.type()) {
            case NAMED_TUPLE:

            case OBJECT:
            case FULL_OBJECT:
            case PARAM_OBJECT:
            case NAMED_OBJECT:

            case ARRAY:
            case FULL_ARRAY:
            case PARAM_ARRAY:
            case NAMED_ARRAY: {
                NTxNode p = context.documentFactory().of(resolveEffectiveId(id));
                p.setSource(context.source());
                p.setRaw(element);
                NTxResolutionContext context2 = context.resolveNode(p);
                onStartParsingItem(id, p, element, context);
                NTxParseHelper.fillAnnotations(element, p);
                NTxArgumentReaderImpl info = new NTxArgumentReaderImpl();
                info.setContext(context2);
                info.setId(id);
                info.setUid(NTxUtils.uid(id));
                info.setElement(NTxUtils.addCompilerDeclarationPath(element, info.parseContext().source()));
                info.setNode(p);
                switch (element.type()) {
                    case TUPLE:
                    case NAMED_TUPLE: {
                        info.setArguments(element.asTuple().get().params().toArray(new NElement[0]));
                        break;
                    }
                    default: {
                        info.setArguments(element.asParametrizedContainer().flatMap(x -> x.params()).orElse(Collections.emptyList()).toArray(new NElement[0]));
                    }
                }
                if (info.allArguments() != null) {
                    NElement[] arguments = info.allArguments();
                    for (int i = 0; i < arguments.length; i++) {
                        info.allArguments()[i] = NTxUtils.addCompilerDeclarationPath(arguments[i], info.parseContext().source());
                    }
                }
                info.setF(f);
                processArguments(info);
                processImplicitStyles(info);
                processChildren(info);
                onFinishParsingItem(info);
                return NOptional.of(p);
            }
        }
        return NOptional.ofNamedEmpty(NMsg.ofC("%s item %s", id(), element));
    }

    protected void processChildren(NTxAllArgumentReader info) {
        NElement element = info.element();
        List<NElement> body = null;
        switch (element.type()) {
            case TUPLE:
            case NAMED_TUPLE: {
                return;
            }
            default: {
                body = element.asListContainer().map(x -> x.children()).orElse(Collections.emptyList());
            }
        }
        for (NElement e : body) {
            info.node().append(new CtrNTxNodeUncompiled(e, info.parseContext().source()));
        }
    }

    @Override
    public NElement toElement(NTxNode item, boolean semantic, NTxEngine engine) {
        if (item instanceof CtrlNTxNodeName) {
            NElement v = ((CtrlNTxNodeName) item).getVarName();
            if (v != null) {
                return v;
            }
        }
        if (item instanceof CtrNTxNodeUncompiled) {
            NElement v = item.getRaw();
            if (v != null) {
                return v;
            }
        }
        if (item instanceof CtrlNTxNodeInclude) {
            List<NElement> v = ((CtrlNTxNodeInclude) item).getCallArgs();
            if (v != null) {
                return NElement.ofTuple(item.type(), v.toArray(new NElement[0]));
            }
        }
        if (item instanceof CtrlNTxNodeImport) {
            List<NElement> v = ((CtrlNTxNodeImport) item).getCallArgs();
            if (v != null) {
                return NElement.ofTuple(item.type(), v.toArray(new NElement[0]));
            }
        }
        if (item instanceof CtrlNTxNodeIf) {
            CtrlNTxNodeIf i = (CtrlNTxNodeIf) item;
            NElement v = i.getCond();
            return NElement.ofTuple(item.type(),
                    v,
                    NElement.ofPair("whenTrue", NElement.ofObject(i.getTrueBloc().stream().map(x -> engine.nodeTypeParser(x.type()).get().toElement(x,semantic , engine)).toArray(NElement[]::new))),
                    NElement.ofPair("whenTrue", NElement.ofObject(i.getFalseBloc().stream().map(x -> engine.nodeTypeParser(x.type()).get().toElement(x, semantic, engine)).toArray(NElement[]::new)))
            );
        }
        if (item instanceof CtrlNTxNodeFor) {
            CtrlNTxNodeFor i = (CtrlNTxNodeFor) item;
            return NElement.ofFullObject(item.type(),
                    new NElement[]{i.getVarName(), i.getVarExpr()},
                    NElement.ofObject(i.getBody().toArray(new NElement[0]))
            );
        }
        if (item instanceof CtrlNTxNodeCall) {
            CtrlNTxNodeCall i = (CtrlNTxNodeCall) item;
            return NElement.ofFullObject(i.getCallName(),
                    i.getCallArgs().toArray(new NElement[0]),
                    i.getCallBody().toArray(new NElement[0])
            );
        }
        return ToElementHelper.of(item, semantic, engine)
                .build();
    }

    @Override
    public NTxNode newNode() {
        NTxNode n = engine().newDefaultNode(id());
        initializeNode(n);
        return n;
    }

    public void initializeNode(NTxNode node) {

    }

    @Override
    public boolean validateNode(NTxNode node) {
        return false;
    }

    protected NScoredCallable<NTxItem> _invalidSupport(NMsg msg, NTxResolutionContext context) {
        msg = msg.asError();
        context.log(msg.asError());
        return NScoredCallable.ofInvalid(msg);
    }

    protected void _logError(NMsg nMsg, NTxResolutionContext context) {
        context.log(nMsg.asError(), context.source());
    }
}
