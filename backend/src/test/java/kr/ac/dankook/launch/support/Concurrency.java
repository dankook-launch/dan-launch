package kr.ac.dankook.launch.support;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntFunction;

public final class Concurrency {
  private Concurrency() {}
  public record Result<T>(T value,Throwable error) { public boolean ok() { return error==null; } }
  public static <T> List<Result<T>> run(int threads,IntFunction<Callable<T>> taskOf) throws InterruptedException {
    if(threads<1) throw new IllegalArgumentException("threads must be positive");
    var pool=Executors.newFixedThreadPool(threads);
    var ready=new CountDownLatch(threads); var start=new CountDownLatch(1);
    try {
      var futures=new ArrayList<Future<T>>();
      for(int i=0;i<threads;i++) {
        var task=taskOf.apply(i);
        futures.add(pool.submit(()->{ ready.countDown(); start.await(); return task.call(); }));
      }
      if(!ready.await(30,TimeUnit.SECONDS)) throw new IllegalStateException("동시 작업 준비 시간 초과");
      start.countDown();
      var out=new ArrayList<Result<T>>();
      for(var future:futures) {
        try { out.add(new Result<>(future.get(30,TimeUnit.SECONDS),null)); }
        catch(ExecutionException e) { out.add(new Result<>(null,e.getCause())); }
        catch(TimeoutException e) { out.add(new Result<>(null,e)); }
      }
      return out;
    } finally { start.countDown(); pool.shutdownNow(); pool.awaitTermination(5,TimeUnit.SECONDS); }
  }
}
