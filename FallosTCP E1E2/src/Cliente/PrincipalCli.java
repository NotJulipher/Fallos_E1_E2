package Cliente;


import javax.swing.*;
import java.awt.*;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;


public class PrincipalCli extends JFrame {
   private static final long MAX_FILE_SIZE = 10 * 1024 * 1024; // 10 MB
   private static final int[] RESERVED_PORTS = {80, 1521, 5432, 21, 22, 23, 4200};
   private static int maxRetries = 5;
   private static long retryDelay = 300; // ms
   private String SERVER_IP = "localhost";
   private int PORT = 12345;
   private Socket socket;
   private DataOutputStream out;
   private DataInputStream in;
   private String clientId;
   private boolean isConnected = false;
   private final Map<String, String> pendingSaves = new HashMap<>(); // key: sender:fileName, value: savePath


   // GUI Components
   private JButton bConectar;
   private JButton bDesconectar;
   private JButton btEnviarMensaje;
   private JButton bEnviarArchivo;
   private JLabel jLabel1;
   private JLabel jLabelIp;
   private JLabel jLabelPort;
   private JLabel jLabelMensaje;
   private JLabel jLabelDestinatario;
   private JScrollPane jScrollPane1;
   private JTextArea mensajesTxt;
   private JTextField ipTxt;
   private JTextField portTxt;
   private JTextField mensajeTxt;
   private JComboBox<String> recipientComboBox;


   public PrincipalCli() {
       initComponents();
       loadConfig();
   }


   private void loadConfig() {
       try (FileInputStream fis = new FileInputStream("config.xml")) {
           Properties props = new Properties();
           props.loadFromXML(fis);
           maxRetries = Integer.parseInt(props.getProperty("maxRetries", String.valueOf(maxRetries)));
           retryDelay = Long.parseLong(props.getProperty("retryDelay", String.valueOf(retryDelay)));
       } catch (Exception e) {
           System.err.println("Error loading config: " + e.getMessage() + ". Using defaults.");
       }
   }


   private void saveConfig() {
       Properties props = new Properties();
       props.setProperty("maxRetries", String.valueOf(maxRetries));
       props.setProperty("retryDelay", String.valueOf(retryDelay));
       try (FileOutputStream fos = new FileOutputStream("config.xml")) {
           props.storeToXML(fos, "Configuración de reintentos");
       } catch (IOException e) {
           System.err.println("Error al guardar config: " + e.getMessage());
       }
   }


   @SuppressWarnings("unchecked")
   private void initComponents() {
       setTitle("Cliente TCP");
       setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
       getContentPane().setLayout(null);
       setSize(new Dimension(520, 480));
       setLocationRelativeTo(null);


       jLabel1 = new JLabel("Cliente TCP");
       jLabel1.setFont(new Font("Tahoma", Font.BOLD, 14));
       jLabel1.setForeground(new Color(204, 0, 0));
       getContentPane().add(jLabel1);
       jLabel1.setBounds(200, 20, 250, 20);


       jLabelIp = new JLabel("IP Servidor:");
       jLabelIp.setFont(new Font("Verdana", 0, 14));
       getContentPane().add(jLabelIp);
       jLabelIp.setBounds(20, 60, 120, 30);


       ipTxt = new JTextField(SERVER_IP);
       ipTxt.setFont(new Font("Verdana", 0, 14));
       getContentPane().add(ipTxt);
       ipTxt.setBounds(140, 60, 200, 30);


       jLabelPort = new JLabel("Puerto:");
       jLabelPort.setFont(new Font("Verdana", 0, 14));
       getContentPane().add(jLabelPort);
       jLabelPort.setBounds(20, 100, 120, 30);


       portTxt = new JTextField(String.valueOf(PORT));
       portTxt.setFont(new Font("Verdana", 0, 14));
       getContentPane().add(portTxt);
       portTxt.setBounds(140, 100, 200, 30);


       bConectar = new JButton("Conectar");
       bConectar.setFont(new Font("Segoe UI", 0, 14));
       bConectar.addActionListener(evt -> conectar());
       getContentPane().add(bConectar);
       bConectar.setBounds(350, 60, 140, 30);


       bDesconectar = new JButton("Desconectar");
       bDesconectar.setFont(new Font("Segoe UI", 0, 14));
       bDesconectar.setEnabled(false);
       bDesconectar.addActionListener(evt -> desconectar());
       getContentPane().add(bDesconectar);
       bDesconectar.setBounds(350, 100, 140, 30);


       jLabelDestinatario = new JLabel("Destinatario:");
       jLabelDestinatario.setFont(new Font("Verdana", 0, 14));
       getContentPane().add(jLabelDestinatario);
       jLabelDestinatario.setBounds(20, 140, 120, 30);


       recipientComboBox = new JComboBox<>();
       recipientComboBox.setFont(new Font("Verdana", 0, 14));
       getContentPane().add(recipientComboBox);
       recipientComboBox.setBounds(140, 140, 200, 30);


       jLabelMensaje = new JLabel("Mensaje:");
       jLabelMensaje.setFont(new Font("Verdana", 0, 14));
       getContentPane().add(jLabelMensaje);
       jLabelMensaje.setBounds(20, 180, 120, 30);


       mensajeTxt = new JTextField();
       mensajeTxt.setFont(new Font("Verdana", 0, 14));
       getContentPane().add(mensajeTxt);
       mensajeTxt.setBounds(140, 180, 200, 30);


       btEnviarMensaje = new JButton("Enviar Mensaje");
       btEnviarMensaje.setFont(new Font("Verdana", 0, 14));
       btEnviarMensaje.setEnabled(false);
       btEnviarMensaje.addActionListener(evt -> enviarMensaje());
       getContentPane().add(btEnviarMensaje);
       btEnviarMensaje.setBounds(350, 180, 140, 30);


       bEnviarArchivo = new JButton("Enviar Archivo");
       bEnviarArchivo.setFont(new Font("Verdana", 0, 14));
       bEnviarArchivo.setEnabled(false);
       bEnviarArchivo.addActionListener(evt -> enviarArchivo());
       getContentPane().add(bEnviarArchivo);
       bEnviarArchivo.setBounds(350, 140, 140, 30);


       mensajesTxt = new JTextArea();
       mensajesTxt.setColumns(20);
       mensajesTxt.setRows(5);
       mensajesTxt.setEditable(false);
       jScrollPane1 = new JScrollPane(mensajesTxt);
       getContentPane().add(jScrollPane1);
       jScrollPane1.setBounds(20, 220, 470, 200);
   }


   private void conectar() {
       try {
           SERVER_IP = ipTxt.getText().trim();
           PORT = Integer.parseInt(portTxt.getText().trim());
           if (PORT < 1024 || PORT > 65535 || isReservedPort(PORT)) {
               JOptionPane.showMessageDialog(this, "Puerto inválido o reservado (1024-65535, no reservado).");
               return;
           }
           connectWithRetry(false);
       } catch (NumberFormatException e) {
           JOptionPane.showMessageDialog(this, "Ingrese un puerto válido.");
       }
   }


   private void connectWithRetry(boolean isReconnect) {
       int attempts = 0;
       while (attempts < maxRetries && !isConnected) {
           attempts++;
           mensajesTxt.append("Intentando " + (isReconnect ? "reconectar" : "conectar") + " - intento " + attempts + "\n");
           try {
               socket = new Socket(SERVER_IP, PORT);
               out = new DataOutputStream(socket.getOutputStream());
               in = new DataInputStream(socket.getInputStream());


               // Recibir ID del cliente
               String idLine = in.readUTF();
               if (idLine.startsWith("ID:")) {
                   clientId = idLine.substring(3);
                   setTitle("Cliente TCP - " + clientId);
                   jLabel1.setText("Cliente TCP - " + clientId);
               }


               isConnected = true;
               bConectar.setEnabled(false);
               bDesconectar.setEnabled(true);
               btEnviarMensaje.setEnabled(true);
               bEnviarArchivo.setEnabled(true);


               startListener();
               return;
           } catch (IOException e) {
               mensajesTxt.append("Fallo: " + e.getMessage() + "\n");
               try {
                   Thread.sleep(retryDelay);
               } catch (InterruptedException ie) {
                   Thread.currentThread().interrupt();
               }
           }
       }
       if (!isConnected) {
           mensajesTxt.append(maxRetries + " reintentos fallidos.\n");
           bConectar.setEnabled(true);
           btEnviarMensaje.setEnabled(false);
           bEnviarArchivo.setEnabled(false);
       }
   }


   private void startListener() {
       new Thread(() -> {
           try {
               while (isConnected) {
                   String fromServer = in.readUTF();
                   if (fromServer.startsWith("CLIENTS:")) {
                       updateRecipientList(fromServer.substring(8));
                   } else if (fromServer.startsWith("FILE_OFFER:")) {
                       handleFileOffer(fromServer);
                   } else if (fromServer.startsWith("FILE_DATA:")) {
                       handleFileData(fromServer);
                   } else if (fromServer.startsWith("FILE_DELIVERED:")) {
                       handleFileDelivered(fromServer);
                   } else if (fromServer.startsWith("FILE_REJECTED:")) {
                       handleFileRejected(fromServer);
                   } else if (fromServer.startsWith("FILE_INVALID:")) {
                       handleFileInvalid(fromServer);
                   } else {
                       mensajesTxt.append(fromServer + "\n");
                   }
               }
           } catch (IOException ex) {
               if (isConnected) {
                   mensajesTxt.append("Conexión perdida: " + ex.getMessage() + "\n");
                   isConnected = false;
                   bConectar.setEnabled(false);
                   bDesconectar.setEnabled(false);
                   btEnviarMensaje.setEnabled(false);
                   bEnviarArchivo.setEnabled(false);
                   recipientComboBox.removeAllItems();
                   connectWithRetry(true);
               }
           }
       }).start();
   }


   private void updateRecipientList(String clients) {
       String[] clientList = clients.split(",");
       recipientComboBox.removeAllItems();
       for (String client : clientList) {
           if (!client.equals(clientId)) {
               recipientComboBox.addItem(client);
           }
       }
   }


   private void handleFileOffer(String fromServer) {
       String[] parts = fromServer.split(":", 4);
       String sender = parts[1];
       String fileName = parts[2];
       long fileSize = Long.parseLong(parts[3]);


       int option = JOptionPane.showConfirmDialog(this, sender + " quiere enviarte: " + fileName + " (" + fileSize + " bytes). ¿Aceptar?", "Oferta de Archivo", JOptionPane.YES_NO_OPTION);
       if (option == JOptionPane.YES_OPTION) {
           JFileChooser chooser = new JFileChooser();
           chooser.setDialogTitle("Guardar Archivo");
           chooser.setSelectedFile(new File(fileName));
           if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
               String savePath = chooser.getSelectedFile().getAbsolutePath();
               pendingSaves.put(sender + ":" + fileName, savePath);
               try {
                   out.writeUTF("FILE_ACCEPT:" + sender + ":" + fileName);
               } catch (IOException e) {
                   mensajesTxt.append("Error enviando aceptación: " + e.getMessage() + "\n");
               }
           } else {
               rejectFile(sender, fileName);
           }
       } else {
           rejectFile(sender, fileName);
       }
   }


   private void rejectFile(String sender, String fileName) {
       try {
           out.writeUTF("FILE_REJECT:" + sender + ":" + fileName);
       } catch (IOException e) {
           mensajesTxt.append("Error enviando rechazo: " + e.getMessage() + "\n");
       }
   }


   private void handleFileData(String fromServer) {
       String[] parts = fromServer.split(":", 4);
       String sender = parts[1];
       String fileName = parts[2];
       long fileSize = Long.parseLong(parts[3]);


       String savePath = pendingSaves.remove(sender + ":" + fileName);
       if (savePath != null) {
           try (FileOutputStream fos = new FileOutputStream(savePath)) {
               byte[] buffer = new byte[4096];
               long bytesReceived = 0;
               int bytesRead;
               while (bytesReceived < fileSize && (bytesRead = in.read(buffer)) != -1) {
                   fos.write(buffer, 0, bytesRead);
                   bytesReceived += bytesRead;
               }
               mensajesTxt.append("Archivo recibido de " + sender + ": " + fileName + " guardado en " + savePath + "\n");
               JOptionPane.showMessageDialog(this, "Archivo guardado: " + savePath);
           } catch (IOException e) {
               mensajesTxt.append("Error guardando archivo: " + e.getMessage() + "\n");
           }
       }
   }


   private void handleFileDelivered(String fromServer) {
       String[] parts = fromServer.split(":", 3);
       String recipient = parts[1];
       String time = parts[2];
       mensajesTxt.append("Archivo entregado a " + recipient + " en " + time + "\n");
   }


   private void handleFileRejected(String fromServer) {
       String[] parts = fromServer.split(":", 2);
       String recipient = parts[1];
       mensajesTxt.append("Archivo rechazado por " + recipient + "\n");
   }


   private void handleFileInvalid(String fromServer) {
       String reason = fromServer.substring(13);
       mensajesTxt.append("Archivo inválido: " + reason + "\n");
   }


   private void desconectar() {
       isConnected = false;
       try {
           if (socket != null && !socket.isClosed()) {
               out.writeUTF("DISCONNECT");
               socket.close();
           }
       } catch (IOException e) {
           mensajesTxt.append("Error desconectando: " + e.getMessage() + "\n");
       } finally {
           bConectar.setEnabled(true);
           bDesconectar.setEnabled(false);
           btEnviarMensaje.setEnabled(false);
           bEnviarArchivo.setEnabled(false);
           recipientComboBox.removeAllItems();
           mensajesTxt.append("Desconectado.\n");
       }
   }


   private void enviarMensaje() {
       String recipient = (String) recipientComboBox.getSelectedItem();
       String message = mensajeTxt.getText().trim();
       if (message.isEmpty()) {
           JOptionPane.showMessageDialog(this, "Escriba un mensaje.");
           return;
       }
       if (recipient == null) {
           JOptionPane.showMessageDialog(this, "Seleccione un destinatario.");
           return;
       }
       try {
           out.writeUTF("MSG:" + recipient + ":" + message);
           mensajesTxt.append("Enviado a " + recipient + ": " + message + "\n");
           mensajeTxt.setText("");
       } catch (IOException e) {
           mensajesTxt.append("Error enviando mensaje: " + e.getMessage() + "\n");
       }
   }


   private void enviarArchivo() {
       String recipient = (String) recipientComboBox.getSelectedItem();
       if (recipient == null) {
           JOptionPane.showMessageDialog(this, "Seleccione un destinatario.");
           return;
       }
       JFileChooser fileChooser = new JFileChooser();
       if (fileChooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
           File file = fileChooser.getSelectedFile();
           String ext = file.getName().toLowerCase();
           if (!ext.endsWith(".pdf") && !ext.endsWith(".jpg") && !ext.endsWith(".txt") && !ext.endsWith(".mp3")) {
               JOptionPane.showMessageDialog(this, "Solo .pdf, .jpg, .txt, .mp3 permitidos.");
               return;
           }
           if (file.length() > MAX_FILE_SIZE) {
               JOptionPane.showMessageDialog(this, "Archivo excede 10 MB.");
               return;
           }
           try {
               out.writeUTF("FILE:" + recipient + ":" + file.getName() + ":" + file.length());
               try (FileInputStream fis = new FileInputStream(file)) {
                   byte[] buffer = new byte[4096];
                   int bytesRead;
                   while ((bytesRead = fis.read(buffer)) != -1) {
                       out.write(buffer, 0, bytesRead);
                   }
                   out.flush();
               }
               mensajesTxt.append("Archivo enviado a " + recipient + ": " + file.getName() + "\n");
           } catch (IOException e) {
               mensajesTxt.append("Error enviando archivo: " + e.getMessage() + "\n");
           }
       }
   }


   private boolean isReservedPort(int port) {
       for (int reserved : RESERVED_PORTS) {
           if (port == reserved) return true;
       }
       return false;
   }


   public static void main(String[] args) {
       java.awt.EventQueue.invokeLater(() -> new PrincipalCli().setVisible(true));
   }
}
