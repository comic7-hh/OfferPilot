FROM nginx:1.27-alpine
ENV API_PROXY_TARGET=http://offerpilot-api:9999
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY dist/ /usr/share/nginx/html/
EXPOSE 4173
CMD ["nginx", "-g", "daemon off;"]
