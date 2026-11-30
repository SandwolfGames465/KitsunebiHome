package android.content;import java.util.Map;
public interface SharedPreferences{String getString(String k,String d);Map<String,?> getAll();boolean contains(String k);Editor edit();
public interface Editor{Editor putString(String k,String v);Editor remove(String k);void apply();}}