package local.filtro.llamadas;

import java.util.ArrayList;
import java.util.List;

/** Caption turns of a filtered call. Unfinished words are shown and later replaced by the final ones. */
final class Transcript {
    private record Turn(String role,StringBuilder words){}
    private final List<Turn> turns=new ArrayList<>(),after=new ArrayList<>();
    private String partial="";
    private boolean over;

    /** The caller has had their turn: words the recognizer still owes go before whatever the filter says next. */
    void over(){over=true;}
    void filter(String words){add(VoiceEngine.AGENT,words);}
    void notice(String words){add("",words);}
    private void add(String role,String words){
        if(!over)settle();
        (over?after:turns).add(new Turn(role,new StringBuilder(words)));
    }
    void partial(String words){partial=clean(words);}
    void caller(String words){
        partial="";
        String text=clean(words);
        if(text.isEmpty())return;
        Turn last=turns.isEmpty()?null:turns.get(turns.size()-1);
        if(last!=null && last.role.equals(VoiceEngine.CALLER))last.words.append(' ').append(text);
        else turns.add(new Turn(VoiceEngine.CALLER,new StringBuilder(text)));
    }
    /** Keeps words the recognizer heard but never confirmed. */
    void settle(){caller(partial);}
    /** Everything the caller has said so far, including unfinished words. */
    String callerWords(){
        StringBuilder all=new StringBuilder();
        for(Turn t:turns)if(t.role.equals(VoiceEngine.CALLER))all.append(t.words).append(' ');
        return all.append(partial).toString().strip();
    }
    int callerWordCount(){
        String all=callerWords();
        return all.isEmpty()?0:all.split("\\s+").length;
    }
    String captions(){
        List<String> lines=new ArrayList<>();
        for(Turn t:turns)lines.add(line(t));
        if(!partial.isEmpty()){
            int end=turns.size()-1;
            if(end>=0 && turns.get(end).role.equals(VoiceEngine.CALLER))lines.set(end,lines.get(end)+" "+partial);
            else lines.add(VoiceEngine.CALLER+"　"+partial);
        }
        for(Turn t:after)lines.add(line(t));
        return String.join("\n",lines);
    }
    private static String line(Turn t){return t.role.isEmpty()?t.words.toString():t.role+"　"+t.words;}
    private static String clean(String words){return words==null?"":words.replaceAll("\\s+"," ").strip();}
}
