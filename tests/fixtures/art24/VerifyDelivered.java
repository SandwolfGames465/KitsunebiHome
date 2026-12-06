public final class VerifyDelivered {
  public static void main(String[] args) throws Exception {
    System.out.println("START " + System.getProperty("java.vm.version"));
    Class<?> cls = Class.forName(args[0]);
    System.out.println("LOADED " + cls.getName());
    System.out.println("METHODS " + cls.getDeclaredMethods().length);
  }
}
