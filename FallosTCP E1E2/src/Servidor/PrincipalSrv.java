package Servidor;


import javax.swing.*;
import java.awt.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;


public class PrincipalSrv extends JFrame {
   private static final long MAX_FILE_SIZE = 10 * 1024 * 1024; // 10 MB
   private int PORT = 12345;
   private ServerSocket serverSocket;
   private final Map<String, DataOutputStream> clientOutputs = new ConcurrentHashMap<>();
   private final Map<String, DataInputStream> clientInputs = new ConcurrentHashMap<>();
   private final Map<String, byte[]> pendingFiles = new ConcurrentHashMap<>(); // key: sender:recipient:fileName, value: file data
   private volatile boolean running = false;
   private int clientCounter = 0;


   // GUI Components
   private JButton bIniciar;
   private JButton bDetener;
   private JLabel jLabel1;
   private JLabel jLabelPort;
   private JScrollPane jScrollPane1;
   private JTextArea mensajesTxt;
   private JTextField portTxt;


   public PrincipalSrv() {
       initComponents();
   }


   @SuppressWarnings("unchecked")
   private void initComponents() {
       setTitle("Servidor TCP");
       setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
       getContentPane().setLayout(null);
       setSize(new Dimension(500, 320));
       setLocationRelativeTo(null);


       jLabel1 = new JLabel("Servidor TCP");
       jLabel1.setFont(new Font("Tahoma", Font.BOLD, 14));
       jLabel1.setForeground(new Color(204, 0, 0));
       getContentPane().add(jLabel1);
       jLabel1.setBounds(180, 10, 160, 20);


       jLabelPort = new JLabel("Puerto:");
       jLabelPort.setFont(new Font("Verdana", 0, 14));
       getContentPane().add(jLabelPort);
       jLabelPort.setBounds(20, 40, 120, 30);


       portTxt = new JTextField(String.valueOf(PORT));
       portTxt.setFont(new Font("Verdana", 0, 14));
       getContentPane().add(portTxt);
       portTxt.setBounds(140, 40, 200, 30);


       bIniciar = new JButton("Iniciar Servidor");
       bIniciar.setFont(new Font("Segoe UI", 0, 18));
       bIniciar.addActionListener(evt -> iniciarServidor());
       getContentPane().add(bIniciar);
       bIniciar.setBounds(20, 80, 200, 40);


       bDetener = new JButton("Detener Servidor");
       bDetener.setFont(new Font("Segoe UI", 0, 18));
       bDetener.setEnabled(false);
       bDetener.addActionListener(evt -> detenerServidor());
       getContentPane().add(bDetener);
       bDetener.setBounds(240, 80, 200, 40);


       mensajesTxt = new JTextArea();
       mensajesTxt.setEditable(false);
       jScrollPane1 = new JScrollPane(mensajesTxt);
       getContentPane().add(jScrollPane1);
       jScrollPane1.setBounds(20, 130, 440, 120);
   }


   private void iniciarServidor() {
       try {
           PORT = Integer.parseInt(portTxt.getText().trim());
           if (PORT < 1024 || PORT > 65535) {
               JOptionPane.showMessageDialog(this, "Puerto inválido (1024-65535).");
               return;
           }
       } catch (NumberFormatException e) {
           JOptionPane.showMessageDialog(this, "Ingrese un puerto válido.");
           return;
       }


       if (!running) {
           running = true;
           bIniciar.setEnabled(false);
           bDetener.setEnabled(true);
           new Thread(() -> {
               try {
                   serverSocket = new ServerSocket(PORT);
                   mensajesTxt.append("Servidor iniciado en " + InetAddress.getLocalHost() + ":" + PORT + "\n");
                   while (running) {
                       Socket clientSocket = serverSocket.accept();
                       handleNewClient(clientSocket);
                   }
               } catch (IOException ex) {
                   if (running) {
                       mensajesTxt.append("Error en servidor: " + ex.getMessage() + "\n");
                   }
               }
           }).start();
       }
   }


   private void handleNewClient(Socket clientSocket) {
       try {
           DataOutputStream out = new DataOutputStream(clientSocket.getOutputStream());
           DataInputStream in = new DataInputStream(clientSocket.getInputStream());
           String clientId;
           synchronized (this) {
               clientId = "Cliente " + (++clientCounter);
           }
           out.writeUTF("ID:" + clientId);
           clientOutputs.put(clientId, out);
           clientInputs.put(clientId, in);
           broadcastClientList();
           mensajesTxt.append("Conectado: " + clientId + "\n");


           new Thread(() -> {
               try {
                   while (running) {
                       String line = in.readUTF();
                       if (line.startsWith("MSG:")) {
                           handleMessage(clientId, line);
                       } else if (line.startsWith("FILE:")) {
                           handleFileUpload(clientId, line, in);
                       } else if (line.startsWith("FILE_ACCEPT:")) {
                           handleFileAccept(clientId, line);
                       } else if (line.startsWith("FILE_REJECT:")) {
                           handleFileReject(clientId, line);
                       } else if (line.equals("DISCONNECT")) {
                           break;
                       }
                   }
               } catch (IOException ex) {
                   mensajesTxt.append("Error con " + clientId + ": " + ex.getMessage() + "\n");
               } finally {
                   disconnectClient(clientId);
               }
           }).start();
       } catch (IOException ex) {
           mensajesTxt.append("Error aceptando cliente: " + ex.getMessage() + "\n");
       }
   }


   private void handleMessage(String sender, String line) {
       String[] parts = line.split(":", 3);
       String recipient = parts[1];
       String message = parts[2];
       DataOutputStream recipientOut = clientOutputs.get(recipient);
       if (recipientOut != null) {
           try {
               recipientOut.writeUTF("Mensaje de " + sender + ": " + message);
               clientOutputs.get(sender).writeUTF("Mensaje entregado a " + recipient + ": " + message);
               mensajesTxt.append("Mensaje de " + sender + " a " + recipient + ": " + message + "\n");
           } catch (IOException e) {
               mensajesTxt.append("Error entregando mensaje: " + e.getMessage() + "\n");
           }
       } else {
           try {
               clientOutputs.get(sender).writeUTF("Destinatario no encontrado: " + recipient);
           } catch (IOException e) {
               // Ignore
           }
       }
   }


   private void handleFileUpload(String sender, String line, DataInputStream in) throws IOException {
       String[] parts = line.split(":", 4);
       String recipient = parts[1];
       String fileName = parts[2];
       long fileSize = Long.parseLong(parts[3]);


       if (fileSize > MAX_FILE_SIZE) {
           clientOutputs.get(sender).writeUTF("FILE_INVALID:Tamaño excede límite");
           // Drain the input to skip file data
           drainInput(in, fileSize);
           return;
       }
       String ext = fileName.toLowerCase();
       if (!ext.endsWith(".pdf") && !ext.endsWith(".jpg") && !ext.endsWith(".txt") && !ext.endsWith(".mp3")) {
           clientOutputs.get(sender).writeUTF("FILE_INVALID:Extensión no permitida");
           drainInput(in, fileSize);
           return;
       }


       byte[] fileData = new byte[(int) fileSize];
       long bytesReceived = 0;
       int bytesRead;
       while (bytesReceived < fileSize && (bytesRead = in.read(fileData, (int) bytesReceived, (int) (fileSize - bytesReceived))) != -1) {
           bytesReceived += bytesRead;
       }


       if (bytesReceived != fileSize) {
           clientOutputs.get(sender).writeUTF("FILE_INVALID:Transferencia incompleta");
           return;
       }


       String key = sender + ":" + recipient + ":" + fileName;
       pendingFiles.put(key, fileData);


       DataOutputStream recipientOut = clientOutputs.get(recipient);
       if (recipientOut != null) {
           recipientOut.writeUTF("FILE_OFFER:" + sender + ":" + fileName + ":" + fileSize);
           mensajesTxt.append("Oferta de archivo de " + sender + " a " + recipient + ": " + fileName + "\n");
       } else {
           clientOutputs.get(sender).writeUTF("Destinatario no encontrado: " + recipient);
           pendingFiles.remove(key);
       }
   }


   private void drainInput(DataInputStream in, long size) throws IOException {
       byte[] buffer = new byte[4096];
       long remaining = size;
       while (remaining > 0) {
           int toRead = (int) Math.min(4096, remaining);
           in.readFully(buffer, 0, toRead);
           remaining -= toRead;
       }
   }


   private void handleFileAccept(String acceptor, String line) {
       String[] parts = line.split(":", 3);
       String sender = parts[1];
       String fileName = parts[2];
       String key = sender + ":" + acceptor + ":" + fileName;
       byte[] fileData = pendingFiles.remove(key);
       if (fileData != null) {
           DataOutputStream acceptorOut = clientOutputs.get(acceptor);
           if (acceptorOut != null) {
               try {
                   acceptorOut.writeUTF("FILE_DATA:" + sender + ":" + fileName + ":" + fileData.length);
                   acceptorOut.write(fileData);
                   acceptorOut.flush();
                   clientOutputs.get(sender).writeUTF("FILE_DELIVERED:" + acceptor + ":" + new Date().toString());
                   mensajesTxt.append("Archivo entregado de " + sender + " a " + acceptor + ": " + fileName + "\n");
               } catch (IOException e) {
                   mensajesTxt.append("Error entregando archivo: " + e.getMessage() + "\n");
               }
           }
       }
   }


   private void handleFileReject(String rejector, String line) {
       String[] parts = line.split(":", 3);
       String sender = parts[1];
       String fileName = parts[2];
       String key = sender + ":" + rejector + ":" + fileName;
       pendingFiles.remove(key);
       DataOutputStream senderOut = clientOutputs.get(sender);
       if (senderOut != null) {
           try {
               senderOut.writeUTF("FILE_REJECTED:" + rejector);
               mensajesTxt.append("Archivo rechazado por " + rejector + " de " + sender + ": " + fileName + "\n");
           } catch (IOException e) {
               // Ignore
           }
       }
   }


   private void broadcastClientList() {
       String clients = String.join(",", clientOutputs.keySet());
       clientOutputs.forEach((id, out) -> {
           try {
               out.writeUTF("CLIENTS:" + clients);
           } catch (IOException e) {
               // Ignore
           }
       });
   }


   private void disconnectClient(String clientId) {
       try {
           clientOutputs.remove(clientId);
           clientInputs.remove(clientId);
           broadcastClientList();
           mensajesTxt.append("Desconectado: " + clientId + "\n");
       } catch (Exception e) {
           // Ignore
       }
   }


   private void detenerServidor() {
       running = false;
       bIniciar.setEnabled(true);
       bDetener.setEnabled(false);
       try {
           clientOutputs.forEach((id, out) -> {
               try {
                   out.writeUTF("Servidor detenido");
                   out.close();
               } catch (IOException e) {
                   // Ignore
               }
           });
           clientOutputs.clear();
           clientInputs.clear();
           pendingFiles.clear();
           if (serverSocket != null && !serverSocket.isClosed()) {
               serverSocket.close();
           }
           mensajesTxt.append("Servidor detenido.\n");
       } catch (IOException ex) {
           mensajesTxt.append("Error deteniendo servidor: " + ex.getMessage() + "\n");
       }
   }


   public static void main(String[] args) {
       java.awt.EventQueue.invokeLater(() -> new PrincipalSrv().setVisible(true));
   }
}
