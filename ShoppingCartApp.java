import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class ShoppingCartApp {
   static final String JDBC_DRIVER = "com.mysql.cj.jdbc.Driver";
   static final String DB_URL = "jdbc:mysql://localhost:3306/shopping_cart";
   static final String USER = "devuser";
   static final String PASSWORD = "devpass123";
   static final int CURRENT_USER_ID = 1;

   public static void main(String[] args) {
      Connection conn = null;
      Scanner scanner = new Scanner(System.in);

      try {
         Class.forName(JDBC_DRIVER);
         System.out.println("Connecting to database...");
         conn = DriverManager.getConnection(DB_URL, USER, PASSWORD);

         while (true) {
            System.out.println("1. Add Product to Cart");
            System.out.println("2. Checkout");
            System.out.println("3. Exit");
            System.out.print("Enter choice: ");

            if (!scanner.hasNextInt()) {
               System.out.println("Invalid choice.");
               scanner.next();   
               continue;
            }

            int choice = scanner.nextInt();

            if (choice == 1) {
               addToCart(conn, scanner);
            } else if (choice == 2) {
               checkout(conn);
            } else if (choice == 3) {
               break;
            } else {
               System.out.println("Invalid choice.");
            }
         }
      } catch (SQLException se) {
         se.printStackTrace();
      } catch (Exception e) {
         e.printStackTrace();
      } finally {
         try {
            if (conn != null)
               conn.close();
         } catch (SQLException se) {
            se.printStackTrace();
         }
         scanner.close();
      }
   }

   public static void addToCart(Connection conn, Scanner scanner) {
      PreparedStatement pstmt = null;
      ResultSet rs = null;
      int productId;
      int quantity;
      int stock;
      int cartId;

      try {
         conn.setAutoCommit(false);
         System.out.print("Enter product_id: ");
         if (!scanner.hasNextInt()) {
            System.out.println("Invalid product ID.");
            scanner.next();
            return;
         }
         productId = scanner.nextInt();

         System.out.print("Enter quantity: ");
         if (!scanner.hasNextInt()) {
            System.out.println("Quantity should be greater than 0.");
            scanner.next();
            return;
         }
         quantity = scanner.nextInt();

         if (quantity <= 0) {
            System.out.println("Quantity should be greater than 0.");
            return;
         }

         pstmt = conn.prepareStatement("SELECT stock FROM Product WHERE product_id = ?");
         pstmt.setInt(1, productId);
         rs = pstmt.executeQuery();

         if (!rs.next()) {
            System.out.println("Invalid product ID.");
            rs.close();
            pstmt.close();
            return;
         }

         stock = rs.getInt("stock");
         rs.close();
         pstmt.close();

         if (stock < quantity) {
            System.out.println("Insufficient stock.");
            return;
         }

         cartId = getOrCreateCartId(conn, CURRENT_USER_ID);
         if (cartId == -1) {
            System.out.println("Invalid user.");
            return;
         }

         pstmt = conn.prepareStatement("SELECT cart_item_id, quantity FROM CartItem WHERE cart_id = ? AND product_id = ?");
         pstmt.setInt(1, cartId);
         pstmt.setInt(2, productId);
         rs = pstmt.executeQuery();

         if (rs.next()) {
            int cartItemId = rs.getInt("cart_item_id");
            int oldQuantity = rs.getInt("quantity");
            rs.close();
            pstmt.close();

            pstmt = conn.prepareStatement("UPDATE CartItem SET quantity = ? WHERE cart_item_id = ?");
            pstmt.setInt(1, oldQuantity + quantity);
            pstmt.setInt(2, cartItemId);
            pstmt.executeUpdate();
            pstmt.close();
         } else {
            rs.close();
            pstmt.close();

            pstmt = conn.prepareStatement("INSERT INTO CartItem(cart_id, product_id, quantity) VALUES(?, ?, ?)");
            pstmt.setInt(1, cartId);
            pstmt.setInt(2, productId);
            pstmt.setInt(3, quantity);
            pstmt.executeUpdate();
            pstmt.close();
         }

         pstmt = conn.prepareStatement("UPDATE Product SET stock = stock - ? WHERE product_id = ?");
         pstmt.setInt(1, quantity);
         pstmt.setInt(2, productId);
         pstmt.executeUpdate();

         System.out.println("Product added to cart.");
         conn.commit();
      } catch (SQLException se) {
         se.printStackTrace();
         try {
            if (conn != null)
               conn.rollback();
         } catch (SQLException se2) {
            se2.printStackTrace();
         }
      } finally {
         try {
            if (rs != null)
               rs.close();
         } catch (SQLException se) {
         }
         try {
            if (pstmt != null)
               pstmt.close();
         } catch (SQLException se) {
         }
         try {
            if (conn != null)
               conn.setAutoCommit(true);
         } catch (SQLException se) {
            se.printStackTrace();
         }
      }
   }

   public static void checkout(Connection conn) {
      PreparedStatement pstmt = null;
      ResultSet rs = null;
      int cartId = -1;
      int walletBalance;
      int totalAmount = 0;
      int billId = -1;
      List<Integer> productIds = new ArrayList<Integer>();
      List<Integer> quantities = new ArrayList<Integer>();
      List<Integer> prices = new ArrayList<Integer>();

      try {
         conn.setAutoCommit(false);

         pstmt = conn.prepareStatement("SELECT cart_id FROM Cart WHERE user_id = ?");
         pstmt.setInt(1, CURRENT_USER_ID);
         rs = pstmt.executeQuery();

         if (rs.next()) {
            cartId = rs.getInt("cart_id");
         }
         rs.close();
         pstmt.close();

         if (cartId == -1) {
            System.out.println("Cart is empty.");
            conn.rollback();
            return;
         }

         pstmt = conn.prepareStatement("SELECT ci.product_id, ci.quantity, p.price FROM CartItem ci, Product p WHERE ci.product_id = p.product_id AND ci.cart_id = ?");
         pstmt.setInt(1, cartId);
         rs = pstmt.executeQuery();

         while (rs.next()) {
            int productId = rs.getInt("product_id");
            int quantity = rs.getInt("quantity");
            int price = rs.getInt("price");

            productIds.add(productId);
            quantities.add(quantity);
            prices.add(price);
            totalAmount = totalAmount + (quantity * price);
         }
         rs.close();
         pstmt.close();

         if (productIds.size() == 0) {
            System.out.println("Cart is empty.");
            conn.rollback();
            return;
         }

         pstmt = conn.prepareStatement("SELECT wallet_balance FROM User WHERE user_id = ?");
         pstmt.setInt(1, CURRENT_USER_ID);
         rs = pstmt.executeQuery();

         if (!rs.next()) {
            System.out.println("Invalid user.");
            rs.close();
            pstmt.close();
            conn.rollback();
            return;
         }

         walletBalance = rs.getInt("wallet_balance");
         rs.close();
         pstmt.close();

         if (walletBalance < totalAmount) {
            System.out.println("Insufficient wallet balance.");
            conn.rollback();
            return;
         }

         pstmt = conn.prepareStatement("UPDATE User SET wallet_balance = wallet_balance - ? WHERE user_id = ?");
         pstmt.setInt(1, totalAmount);
         pstmt.setInt(2, CURRENT_USER_ID);
         pstmt.executeUpdate();
         pstmt.close();

         pstmt = conn.prepareStatement("INSERT INTO Bill(user_id, total_amount, created_at) VALUES(?, ?, NOW())", Statement.RETURN_GENERATED_KEYS);
         pstmt.setInt(1, CURRENT_USER_ID);
         pstmt.setInt(2, totalAmount);
         pstmt.executeUpdate();

         rs = pstmt.getGeneratedKeys();
         if (rs.next()) {
            billId = rs.getInt(1);
         }
         rs.close();
         pstmt.close();

         if (billId == -1) {
            conn.rollback();
            return;
         }

         pstmt = conn.prepareStatement("INSERT INTO BillItem(bill_id, product_id, quantity, price) VALUES(?, ?, ?, ?)");
         for (int i = 0; i < productIds.size(); i++) {
            pstmt.setInt(1, billId);
            pstmt.setInt(2, productIds.get(i));
            pstmt.setInt(3, quantities.get(i));
            pstmt.setInt(4, prices.get(i));
            pstmt.executeUpdate();
         }
         pstmt.close();

         pstmt = conn.prepareStatement("DELETE FROM CartItem WHERE cart_id = ?");
         pstmt.setInt(1, cartId);
         pstmt.executeUpdate();
         pstmt.close();

         pstmt = conn.prepareStatement("DELETE FROM Cart WHERE cart_id = ?");
         pstmt.setInt(1, cartId);
         pstmt.executeUpdate();
         pstmt.close();

         conn.commit();
         System.out.println("Checkout successful. Total amount: " + totalAmount);
      } catch (SQLException se) {
         se.printStackTrace();
         try {
            if (conn != null)
               conn.rollback();
         } catch (SQLException se2) {
            se2.printStackTrace();
         }
      } finally {
         try {
            if (rs != null)
               rs.close();
         } catch (SQLException se) {
         }
         try {
            if (pstmt != null)
               pstmt.close();
         } catch (SQLException se) {
         }
         try {
            if (conn != null)
               conn.setAutoCommit(true);
         } catch (SQLException se) {
            se.printStackTrace();
         }
      }
   }

   public static int getOrCreateCartId(Connection conn, int userId) throws SQLException {
      PreparedStatement pstmt = null;
      ResultSet rs = null;
      int cartId = -1;

      try {
         pstmt = conn.prepareStatement("SELECT user_id FROM User WHERE user_id = ?");
         pstmt.setInt(1, userId);
         rs = pstmt.executeQuery();

         if (!rs.next()) {
            rs.close();
            pstmt.close();
            return -1;
         }
         rs.close();
         pstmt.close();

         pstmt = conn.prepareStatement("SELECT cart_id FROM Cart WHERE user_id = ?");
         pstmt.setInt(1, userId);
         rs = pstmt.executeQuery();

         if (rs.next()) {
            cartId = rs.getInt("cart_id");
            rs.close();
            pstmt.close();
            return cartId;
         }
         rs.close();
         pstmt.close();

         pstmt = conn.prepareStatement("INSERT INTO Cart(user_id) VALUES(?)", Statement.RETURN_GENERATED_KEYS);
         pstmt.setInt(1, userId);
         pstmt.executeUpdate();

         rs = pstmt.getGeneratedKeys();
         if (rs.next()) {
            cartId = rs.getInt(1);
         }

         return cartId;
      } finally {
         try {
            if (rs != null)
               rs.close();
         } catch (SQLException se) {
         }
         try {
            if (pstmt != null)
               pstmt.close();
         } catch (SQLException se) {
         }
      }
   }
}
