package com.humor4fun.livingvillages;

import java.lang.ref.*;
import java.util.*;
import java.util.function.Function;

/** Mutable Gson objects require identity keys; ordinary WeakHashMap uses their changing hashCode. */
final class ClearingIdentityCache<K,V> {
  private static final class Key<T> extends WeakReference<T> {
    private final int hash;
    Key(T value,ReferenceQueue<T> queue){super(value,queue);hash=System.identityHashCode(value);}
    @Override public int hashCode(){return hash;}
    @Override public boolean equals(Object other){return this==other||other instanceof Key<?> key&&get()!=null&&get()==key.get();}
  }
  private final ReferenceQueue<K> queue=new ReferenceQueue<>();
  private final Map<Key<K>,V> values=new HashMap<>();
  private void reap(){Reference<? extends K> key;while((key=queue.poll())!=null)values.remove(key);}
  V get(K key){reap();return values.get(new Key<>(key,null));}
  void put(K key,V value){reap();values.put(new Key<>(key,queue),value);}
  V computeIfAbsent(K key,Function<K,V> factory){var value=get(key);if(value==null){value=factory.apply(key);put(key,value);}return value;}
  void remove(K key){reap();values.remove(new Key<>(key,null));}
}
